package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.MarkRow;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTruthPageRenewalGameTests {
    private TwohTruthPageRenewalGameTests() {}

    @GameTest(template = "empty", batch = "twoh_h5d2")
    public static void truthPageRenewalRotatesNonceAndPreservesTargets(GameTestHelper helper) {
        List<OverwritePagePayload> pages = new ArrayList<>();
        var player = recordPayloads(helper, OverwritePagePayload.class, pages);
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        var level = helper.getLevel();
        long openedAt = clock.getGameTime();
        var origin = helper.absolutePos(BlockPos.ZERO);
        var firstBlock = origin.offset(6, 12, 0);
        var otherBlock = origin.offset(6, 12, 4);
        var oldFirstBlock = level.getBlockState(firstBlock);
        var oldOtherBlock = level.getBlockState(otherBlock);
        var firstCow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var newerCow = helper.spawn(EntityType.COW, new BlockPos(3, 1, 2));
        // Both targets must remain marked through two page renewals (10,800 ticks).
        net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Integer> duration =
                TwohConfig.SERVER.getValues().get(List.of("markDuration0Seconds"));
        int priorDuration = duration.get();
        try {
            duration.set(600);
            var stand = summonStand(helper, player);
            stand.setManuallyControlled(true);
            level.setBlockAndUpdate(firstBlock, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(otherBlock, Blocks.STONE.defaultBlockState());
            aimAtBlock(stand, firstBlock);
            helper.assertTrue(OverwriteMarks.contact(player, firstCow), "Could not create the first mark");
            var nonce = openPage(helper, player).nonce();
            helper.assertTrue(pages.size() == 1 && !pages.getFirst().renewal() && pages.getFirst().nonce().equals(nonce),
                    "An ordinary open must send one initial page carrying the active nonce");
            var initial = pages.getFirst();
            helper.assertTrue(initial.crosshair() != null
                    && firstBlock.equals(initial.crosshair().position()),
                    "The initial page must lock the first block");
            var marked = markRow(helper, initial, firstCow.getId());
            var mark = new TargetRef(TargetKind.MARK, marked.row());
            int harm = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("harm"));
            var operation = new Operation(harm, TargetMode.CROSSHAIR, 4, -1, -1, false, null, -1);
            TwohSoulEnergy.set(player, 5_000);
            var data = TwohOverwriteRuntime.state(player);
            var originalBinding = data.session.resolve(mark);
            helper.assertTrue(originalBinding != null && firstCow.getUUID().equals(originalBinding.identity()),
                    "The original row must identify the first cow");

            clock.setGameTime(openedAt + 200);
            helper.assertTrue(OverwriteMarks.contact(player, newerCow), "Could not add the newer mark");
            keepAlive(helper, clock, player, nonce, openedAt, 5_200);
            var newerBinding = new TwohOverwriteRuntime.Bound(TargetKind.MARK, newerCow.getUUID(), false);
            var newerRow = data.session.ref(newerBinding);
            helper.assertTrue(newerRow.row() > mark.row(), "The newer mark must have been issued after the first row");

            aimAtBlock(stand, otherBlock);
            var currentAim = OverwriteTargetLock.capture(level, player, stand);
            helper.assertTrue(currentAim != null && otherBlock.equals(currentAim.selection().position()),
                    "The renewal fixture must aim at a different block");
            long renewedAt = openedAt + 5_400;
            clock.setGameTime(renewedAt);
            dispatch(player, roundTrip(helper, OverwriteClientPayloads.PageRenew.STREAM_CODEC,
                    new OverwriteClientPayloads.PageRenew(nonce)));
            helper.assertTrue(pages.size() == 2, "The renewal must physically send exactly one full Truth Page");
            var renewed = roundTrip(helper, OverwritePagePayload.STREAM_CODEC, pages.getLast());
            helper.assertTrue(renewed.renewal() && !renewed.nonce().equals(nonce)
                    && renewed.nonce().equals(data.session.nonce()) && renewed.expiresAt() == openedAt + 6_000,
                    "The renewal packet must carry the new active nonce, renewal flag and fresh idle expiry");
            helper.assertTrue(renewed.crosshair() != null && renewed.crosshair().present()
                    && initial.crosshair().position().equals(renewed.crosshair().position()),
                    "Renewal must retain the original block lock after the player looks away");
            var restoredMark = markRow(helper, renewed, firstCow.getId());
            helper.assertTrue(restoredMark.row() == mark.row()
                    && markRow(helper, renewed, newerCow.getId()).row() == newerRow.row()
                    && originalBinding.equals(data.session.resolve(mark)),
                    "Renewal must preserve both issued mark indices and their target identity");

            float health = firstCow.getHealth();
            dispatch(player, new OverwriteClientPayloads.Arm(nonce, mark, operation, -1));
            helper.assertTrue(firstCow.getHealth() == health, "A write carrying the retired nonce reached the old mark");
            dispatch(player, new OverwriteClientPayloads.Arm(renewed.nonce(), mark, operation, -1));
            helper.assertTrue(firstCow.getHealth() < health && newerCow.getHealth() == newerCow.getMaxHealth(),
                    "The renewed nonce must write at once to the original mark only");

            dispatch(player, new OverwriteClientPayloads.PageClose(nonce));
            helper.assertTrue(data.session != null && data.session.matches(player, renewed.nonce()),
                    "A close carrying the retired nonce closed the renewed page");

            level.setBlockAndUpdate(firstBlock, Blocks.AIR.defaultBlockState());
            keepAlive(helper, clock, player, renewed.nonce(), renewedAt, 5_200);
            clock.setGameTime(renewedAt + 5_400);
            dispatch(player, new OverwriteClientPayloads.PageRenew(renewed.nonce()));
            helper.assertTrue(pages.size() == 3 && pages.getLast().renewal() && pages.getLast().crosshair() == null
                    && originalBinding.equals(data.session.resolve(mark)),
                    "Renewal must drop a lost block lock while keeping the original mark and ignoring the new aim");
            dispatch(player, new OverwriteClientPayloads.PageClose(pages.getLast().nonce()));
            helper.assertTrue(data.session == null, "A close carrying the active nonce must still work");
        } finally {
            duration.set(priorDuration);
            clock.setGameTime(openedAt);
            level.setBlockAndUpdate(firstBlock, oldFirstBlock);
            level.setBlockAndUpdate(otherBlock, oldOtherBlock);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_h5d2")
    public static void truthPageRenewalRequiresLifetimeThresholdAndMatchingNonce(GameTestHelper helper) {
        List<OverwritePagePayload> pages = new ArrayList<>();
        var player = recordPayloads(helper, OverwritePagePayload.class, pages);
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long openedAt = clock.getGameTime();
        try {
            summonStand(helper, player);
            var original = openPage(helper, player);
            var nonce = original.nonce();
            keepAlive(helper, clock, player, nonce, openedAt, 5_200);
            var data = TwohOverwriteRuntime.state(player);

            clock.setGameTime(openedAt + 5_399);
            dispatch(player, new OverwriteClientPayloads.PageRenew(nonce));
            helper.assertTrue(data.session == original && original.nonce().equals(nonce) && pages.size() == 1,
                    "Renewal must be rejected with 601 lifetime ticks left even though idle expiry is closer");

            clock.setGameTime(openedAt + 5_400);
            var wrongNonce = new SessionNonce(nonce.high() ^ 1L, nonce.low());
            dispatch(player, new OverwriteClientPayloads.PageRenew(wrongNonce));
            helper.assertTrue(data.session == original && original.nonce().equals(nonce) && pages.size() == 1,
                    "Renewal must reject a mismatched nonce at the lifetime threshold");
            dispatch(player, new OverwriteClientPayloads.PageRenew(nonce));
            helper.assertTrue(data.session != null && !data.session.nonce().equals(nonce) && pages.size() == 2,
                    "Renewal must accept the active nonce with exactly 600 lifetime ticks left");

            var renewed = data.session;
            long renewedAt = openedAt + 5_400;
            long deadline = renewedAt + 6_000;
            keepAlive(helper, clock, player, renewed.nonce(), renewedAt, 5_600);
            clock.setGameTime(deadline - 1);
            helper.assertTrue(TwohOverwriteSession.acceptRequest(player, renewed.nonce()) && renewed.expiresAt() == deadline,
                    "The renewed page must stay usable until one tick before its own 6,000-tick cap");
            clock.setGameTime(deadline);
            tickPage(player);
            helper.assertTrue(data.session == null, "The renewed page must close at its own 6,000-tick cap");
        } finally {
            clock.setGameTime(openedAt);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_h5d2")
    public static void truthPageRenewalExpiresAfterFreshIdleWindow(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long openedAt = clock.getGameTime();
        try {
            summonStand(helper, player);
            var nonce = openPage(helper, player).nonce();
            keepAlive(helper, clock, player, nonce, openedAt, 5_200);
            clock.setGameTime(openedAt + 5_400);
            fillRequestBudget(helper, player);
            dispatch(player, new OverwriteClientPayloads.PageRenew(nonce));
            var data = TwohOverwriteRuntime.state(player);
            helper.assertTrue(data.session != null && data.session.nonce().equals(nonce),
                    "Renewal must respect the existing request limit");

            long renewedAt = openedAt + 5_420;
            clock.setGameTime(renewedAt);
            dispatch(player, new OverwriteClientPayloads.PageRenew(nonce));
            var renewed = data.session;
            long expiry = renewedAt + 600;
            helper.assertTrue(renewed != null && !renewed.nonce().equals(nonce) && renewed.expiresAt() == expiry,
                    "Renewal must open a fresh 600-tick idle window once the request budget recovers");

            clock.setGameTime(expiry - 1);
            tickPage(player);
            helper.assertTrue(data.session == renewed && renewed.alive(player),
                    "The renewed page must still be live one tick before idle expiry");
            clock.setGameTime(expiry);
            tickPage(player);
            helper.assertTrue(data.session == null, "The renewed page must close at exactly 600 idle ticks");
        } finally {
            clock.setGameTime(openedAt);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_h5d2")
    public static void truthPageEmptyQuoteKeepsOnlySenderAlive(GameTestHelper helper) {
        List<OverwriteQuotes.Reply> replies = new ArrayList<>();
        var player = recordPayloads(helper, OverwriteQuotes.Reply.class, replies);
        var control = new TwohMockPlayer(helper);
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long openedAt = clock.getGameTime();
        try {
            summonStand(helper, player);
            summonStand(helper, control);
            var page = openPage(helper, player);
            var inactive = openPage(helper, control);
            var controlData = TwohOverwriteRuntime.state(control);
            helper.assertTrue(page.expiresAt() == openedAt + 600 && inactive.expiresAt() == openedAt + 600,
                    "Both pages must start with the same 600-tick idle window");
            for (int elapsed = 200; elapsed <= 1_200; elapsed += 200) {
                clock.setGameTime(openedAt + elapsed);
                dispatch(player, roundTrip(helper, OverwriteQuotes.Request.STREAM_CODEC,
                        new OverwriteQuotes.Request(page.nonce(), elapsed, List.of())));
                tickPage(player);
                tickPage(control);
                helper.assertTrue(page.alive(player) && TwohOverwriteRuntime.state(player).session == page
                        && page.expiresAt() == openedAt + elapsed + 600,
                        "The empty quote must advance the sender's idle expiry at elapsed tick " + elapsed);
                helper.assertTrue(controlData.session == (elapsed < 600 ? inactive : null),
                        "The inactive control must close at tick 600 independently of the sender");
            }
            clock.setGameTime(openedAt + 1_400);
            for (int question = 0; question < 10; question++) {
                // for a page that is not his: it counts, and renews none
                dispatch(player, new OverwriteQuotes.Request(new SessionNonce(0, 1), question, List.of()));
            }
            dispatch(player, new OverwriteQuotes.Request(page.nonce(), 1_400, List.of()));
            helper.assertTrue(page.expiresAt() == openedAt + 1_800,
                    "An empty quote must respect the existing request limit");
            helper.assertTrue(replies.isEmpty(), "Empty quote requests must never send an overwrite_quote_result");
        } finally {
            clock.setGameTime(openedAt);
        }
        helper.succeed();
    }

    private static MarkRow markRow(GameTestHelper helper, OverwritePagePayload page, int entityId) {
        var row = page.marks().stream().filter(mark -> mark.entityId() == entityId).findFirst().orElse(null);
        helper.assertTrue(row != null, "The page must contain a mark row for entity " + entityId);
        return row;
    }

    private static <T extends CustomPacketPayload> TwohMockPlayer recordPayloads(
            GameTestHelper helper, Class<T> type, List<T> payloads) {
        return new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && type.isInstance(custom.payload())) {
                payloads.add(type.cast(custom.payload()));
            }
        });
    }

    private static StandEntity summonStand(GameTestHelper helper, TwohMockPlayer player) {
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(player, power), "The test player could not summon The World Over Heaven");
        return power.getSummonedStandEntity();
    }

    private static void aimAtBlock(StandEntity stand, BlockPos block) {
        Vec3 eye = Vec3.atCenterOf(block).add(-0.5 - 1.7 - stand.getBbWidth() / 2, -0.3, 0);
        stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
        stand.setXRot(0);
        stand.setYRot(-90);
        stand.setYHeadRot(-90);
    }

    private static TwohOverwritePage openPage(GameTestHelper helper, TwohMockPlayer player) {
        helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The test player could not open the Truth Page");
        return TwohOverwriteRuntime.state(player).session;
    }

    private static void keepAlive(GameTestHelper helper, ServerLevelData clock, TwohMockPlayer player,
            SessionNonce nonce, long openedAt, int throughTick) {
        for (int elapsed = 400; elapsed <= throughTick; elapsed += 400) {
            clock.setGameTime(openedAt + elapsed);
            helper.assertTrue(TwohOverwriteSession.acceptRequest(player, nonce),
                    "Direct page admission failed at elapsed tick " + elapsed);
        }
    }

    private static void fillRequestBudget(GameTestHelper helper, TwohMockPlayer player) {
        for (int request = 0; request < 10; request++) {
            helper.assertTrue(TwohOverwriteSession.acceptRequest(player), "Could not fill the request budget");
        }
    }

    private static void dispatch(TwohMockPlayer player, CustomPacketPayload payload) {
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
    }

    private static <T> T roundTrip(GameTestHelper helper, StreamCodec<FriendlyByteBuf, T> codec, T payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, payload);
            T decoded = codec.decode(buffer);
            helper.assertFalse(buffer.isReadable(), "H5-D2 payload codec left unread bytes");
            return decoded;
        } finally {
            buffer.release();
        }
    }

    private static void tickPage(TwohMockPlayer player) {
        player.tickCount = 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }
}
