package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.InitialMarkFxPayload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverwriteFxGameTests {
    private TwohOverwriteFxGameTests() {}

    @GameTest(template = "empty", batch = "twoh_overwrite_fx")
    public static void firstMarkFxReachesTargetWatcherAndKeepsMarkerPrivate(GameTestHelper helper) {
        var author = new Recipient(helper);
        var observer = new Recipient(helper);
        var stand = summon(helper, author.player);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        try {
            track(helper, observer.player, target);
            track(helper, author.player, target);
            assertTargetOnlyWatcher(helper, observer.player, author.player);

            var hit = target.getBoundingBox().getCenter().add(0.1, -0.15, 0.1);
            helper.assertTrue(OverwriteMarks.contact(author.player, target, hit), "The initial touch did not mark the cow");
            var sent = observer.payloads(InitialMarkFxPayload.class);
            var expected = List.of(new InitialMarkFxPayload(author.player.getId(), target.getId(), hit,
                    sent.isEmpty() ? 0L : sent.getFirst().seed()));
            helper.assertTrue(sent.equals(expected),
                    "The target watcher must receive exactly one initial mark FX at the touch point");
            helper.assertTrue(author.payloads(InitialMarkFxPayload.class).equals(expected),
                    "The author watching the target must receive exactly one initial mark FX, with the watcher's seed");
            var privateUpdates = author.payloads(TouchMarksV2Payload.class);
            helper.assertTrue(privateUpdates.size() == 1 && privateUpdates.getFirst().marks().size() == 1
                            && privateUpdates.getFirst().marks().getFirst().entityId() == target.getId(),
                    "The author must receive exactly one private marker for the cow");
            helper.assertTrue(observer.payloads(TouchMarksV2Payload.class).isEmpty(),
                    "The target watcher must not receive the author's private marker");

            var clock = helper.getLevel().getServer().getWorldData().overworldData();
            long firstTouch = clock.getGameTime();
            try {
                clock.setGameTime(firstTouch + 1);
                var source = DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK, stand);
                helper.assertTrue(target.hurt(source, 1), "The Stand's refresh hit did not land");
                var marks = OverwriteMarks.marks(author.player);
                helper.assertTrue(marks.size() == 1 && marks.getFirst().contactGameTime() == firstTouch + 1,
                        "The landed refresh hit must update the existing mark's contact time");
                helper.assertTrue(author.payloads(InitialMarkFxPayload.class).equals(expected)
                                && observer.payloads(InitialMarkFxPayload.class).equals(expected),
                        "Refreshing a mark must not replay the initial mark FX");
                var refreshed = author.payloads(TouchMarksV2Payload.class);
                long firstExpiry = privateUpdates.getFirst().marks().getFirst().expiresAt();
                helper.assertTrue(firstExpiry != Long.MAX_VALUE && refreshed.size() == 2
                                && !refreshed.getLast().reset()
                                && refreshed.getLast().removedIds().isEmpty()
                                && refreshed.getLast().marks().equals(List.of(
                                        new TouchMarksV2Payload.Mark(target.getId(), false, false, firstExpiry + 1)))
                                && observer.payloads(TouchMarksV2Payload.class).isEmpty(),
                        "Only the author should receive one delta with the refreshed deadline");
                helper.assertTrue(OverwriteMarks.contact(author.player, target, hit)
                                && author.payloads(TouchMarksV2Payload.class).equals(refreshed)
                                && observer.payloads(TouchMarksV2Payload.class).isEmpty(),
                        "Touching again in the same tick must not resend an unchanged mark");
            } finally {
                clock.setGameTime(firstTouch);
            }
        } finally {
            OverwriteMarks.forget(author.player, target.getUUID());
            target.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_fx")
    public static void eraseFxReachesAnObserverWhoOnlyWatchesTheErasedTarget(GameTestHelper helper) {
        var author = new Recipient(helper);
        var observer = new Recipient(helper);
        summon(helper, author.player);
        if (rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.restrictionsEnabled()) {
            TwohMaterialAreaRuntimeGameTests.giveSpineAndThree(author.player);
        }
        TwohSoulEnergy.grantAscension(author.player);
        TwohSoulEnergy.set(author.player, 1000);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        try {
            track(helper, author.player, target);
            track(helper, observer.player, target);
            assertTargetOnlyWatcher(helper, observer.player, author.player);
            helper.assertTrue(OverwriteMarks.contact(author.player, target), "The erase fixture could not mark its target");

            var runtime = new TwohOverwriteRuntime();
            var data = TwohOverwriteRuntime.state(author.player);
            helper.assertTrue(runtime.openPage(author.player), "The erase fixture could not open the overwrite page");
            var page = data.session.open(author.player, data);
            var row = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
            var erase = TheWorldOverHeavenAddon.id("erase");
            var operation = new Operation(OverwriteDefinitions.current().indexOf(erase), TargetMode.CROSSHAIR,
                    0, -1, -1, false, null, -1);
            TwohOverwriteWrites.arm(author.player, new OverwriteClientPayloads.Arm(page.nonce(), row, operation, -1));
            helper.assertTrue(target.isRemoved(),
                    "Pressing Write must erase the marked cow immediately");
            helper.assertTrue(author.overwriteFx(FxKind.CHARGE_START).isEmpty()
                            && observer.overwriteFx(FxKind.CHARGE_START).isEmpty(),
                    "The immediate erase must not start a charge effect");
            var successes = author.overwriteFx(FxKind.SUCCESS);
            helper.assertTrue(successes.size() == 1 && successes.getFirst().operations().size() == 1
                            && successes.getFirst().operations().getFirst().operationId().equals(erase)
                            && successes.getFirst().targets().getFirst().entityId() == target.getId(),
                    "The author must receive exactly one successful erase FX for the erased cow");
            helper.assertTrue(observer.overwriteFx(FxKind.SUCCESS).equals(successes),
                    "The target-only watcher must receive exactly one successful erase FX after target removal");
        } finally {
            OverwriteMarks.forget(author.player, target.getUUID());
            target.discard();
        }
        helper.succeed();
    }

    private static StandEntity summon(GameTestHelper helper, ServerPlayer author) {
        var level = helper.getLevel();
        level.addNewPlayer(author);
        TwohTestIsolation.of(helper).guard(author);
        helper.assertTrue(level.getChunkSource().chunkMap.entityMap.containsKey(author.getId()),
                "The fixture author must be registered with the native entity tracker");
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(author);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                        && stand.summon(author, power), "The fixture could not summon The World Over Heaven");
        return power.getSummonedStandEntity();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_fx")
    public static void ledgerRestoresOnlyTheWritersOwnRecordWithZeroSouls(GameTestHelper helper) {
        var author = new Recipient(helper).player;
        var other = new Recipient(helper).player;
        summon(helper, author);
        summon(helper, other);
        var speed = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("effect_beneficial"));
        helper.assertTrue(LivingOverwriteHandlers.apply(author, author, speed, "minecraft:speed", 1, null, 17),
                "Fixture could not write the lasting effect");
        var record = OverwriteStates.records(author).getFirst();
        var restore = new ServerboundCustomPayloadPacket(new OverwriteClientPayloads.EndProcess(
                TwohOverwriteView.authored(author).getFirst().id()));
        NetworkRegistry.handleModdedPayload(other.connection, restore);
        TwohSoulEnergy.set(author, 0);
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            helper.assertTrue(OverwriteStates.find(author, record.id()) != null, "Another player restored the record");
            NetworkRegistry.handleModdedPayload(author.connection, restore);
            helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
                helper.assertTrue(OverwriteStates.find(author, record.id()) == null && TwohSoulEnergy.get(author) == 0
                                && TwohOverwriteView.authored(author).isEmpty(),
                        "The writer's ledger button must restore the record for free once he has spoken");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_fx")
    public static void successfulWritesPlayOffenseSupportAndNegationCues(GameTestHelper helper) {
        var author = new Recipient(helper).player;
        summon(helper, author);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var heard = new ArrayList<ResourceLocation>();
        var position = new ArrayList<net.minecraft.world.phys.Vec3>();
        Consumer<PlayLevelSoundEvent.AtPosition> listen = event -> {
            if (event.getLevel() == helper.getLevel() && event.getSound() != null) {
                var id = event.getSound().value().getLocation();
                if (id.getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID) && id.getPath().startsWith("twoh.overwrite_")) {
                    heard.add(id);
                    position.add(event.getPosition());
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, listen);
        try {
            TwohSoulEnergy.set(author, 1000);
            helper.assertTrue(OverwriteMarks.contact(author, target), "The cow needs a mark");
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.MARK, target.getUUID(), false);
            var ref = new TargetRef(TargetKind.MARK, 0);
            // 4 damage: the least harm.json accepts
            var harm = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("harm"), TargetMode.CROSSHAIR, 4, "", "", false, null);
            var speed = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("effect_beneficial"), TargetMode.CROSSHAIR,
                    1, "", "minecraft:speed", false, null);
            helper.assertValueEqual(TwohOverwriteWrites.write(author, bound, ref, harm).code(), ResultCode.SUCCESS, "Harm");
            helper.assertValueEqual(TwohOverwriteWrites.write(author, bound, ref, speed).code(), ResultCode.SUCCESS, "Speed");
            var state = OverwriteStates.records(target).getFirst();
            var restore = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR,
                    0, "", "", false, state.id());
            helper.assertValueEqual(TwohOverwriteWrites.write(author, bound, ref, restore).code(), ResultCode.SUCCESS, "Restore");
            TwohSoulEnergy.set(author, 0);
            helper.assertValueEqual(TwohOverwriteWrites.write(author, bound, ref, speed).code(), ResultCode.NO_SOULS,
                    "Unpaid support write");
            helper.assertValueEqual(heard, List.of(TheWorldOverHeavenAddon.id("twoh.overwrite_offense"),
                    TheWorldOverHeavenAddon.id("twoh.overwrite_support"), TheWorldOverHeavenAddon.id("twoh.overwrite_negate")),
                    "Only successful writes should play their category cue");
            helper.assertTrue(position.stream().allMatch(target.position()::equals), "Cues must play on the written target");
        } finally {
            NeoForge.EVENT_BUS.unregister(listen);
            OverwriteMarks.forget(author, target.getUUID());
            target.discard();
        }
        helper.succeed();
    }

    private static void track(GameTestHelper helper, ServerPlayer watcher, Entity target) {
        var chunkMap = helper.getLevel().getChunkSource().chunkMap;
        var tracked = chunkMap.entityMap.get(target.getId());
        helper.assertTrue(tracked != null, "The fixture target must be registered with the native entity tracker");
        var chunk = target.chunkPosition();
        watcher.setChunkTrackingView(ChunkTrackingView.of(chunk, 2));
        watcher.connection.chunkSender.dropChunk(watcher, chunk);
        tracked.updatePlayer(watcher);
        helper.assertTrue(chunkMap.getPlayersWatching(target).contains(watcher),
                "The native entity tracker did not pair the fixture watcher with the target");
    }

    private static void assertTargetOnlyWatcher(GameTestHelper helper, ServerPlayer observer, ServerPlayer author) {
        helper.assertTrue(!helper.getLevel().getChunkSource().chunkMap.getPlayersWatching(author).contains(observer),
                "The fixture observer must watch the target without watching the caster");
    }

    private static final class Recipient {
        private final TwohMockPlayer player;
        private final List<CustomPacketPayload> packets = new ArrayList<>();

        private Recipient(GameTestHelper helper) {
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    packets.add(custom.payload());
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
        }

        private <T extends CustomPacketPayload> List<T> payloads(Class<T> type) {
            return packets.stream().filter(type::isInstance).map(type::cast).toList();
        }

        private List<OverwriteFxPayload> overwriteFx(FxKind kind) {
            return payloads(OverwriteFxPayload.class).stream().filter(packet -> packet.kind() == kind).toList();
        }
    }
}
