package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.InitialMarkFxPayload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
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
            var expected = List.of(new InitialMarkFxPayload(author.player.getId(), target.getId(), hit));
            helper.assertTrue(OverwriteMarks.contact(author.player, target, hit), "The initial touch did not mark the cow");
            helper.assertTrue(observer.payloads(InitialMarkFxPayload.class).equals(expected),
                    "The target watcher must receive exactly one initial mark FX at the touch point");
            helper.assertTrue(author.payloads(InitialMarkFxPayload.class).equals(expected),
                    "The author watching the target must receive exactly one initial mark FX");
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
                helper.assertTrue(author.payloads(TouchMarksV2Payload.class).equals(privateUpdates)
                                && observer.payloads(TouchMarksV2Payload.class).isEmpty(),
                        "Refreshing a mark must not resend or share the private marker");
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
            TwohOverwriteRuntime.arm(author.player, new OverwriteClientPayloads.Arm(page.nonce(), row, operation, -1));
            helper.assertTrue(data.assignments.size() == 1 && runtime.startCharge(author.player),
                    "The erase fixture could not arm and start its charge");

            var starts = author.overwriteFx(FxKind.CHARGE_START);
            helper.assertTrue(starts.size() == 1, "The author must receive exactly one erase charge FX");
            helper.assertTrue(observer.overwriteFx(FxKind.CHARGE_START).equals(starts),
                    "The target-only watcher must receive exactly one erase charge FX");
            var clock = helper.getLevel().getServer().getWorldData().overworldData();
            long start = clock.getGameTime();
            try {
                clock.setGameTime(start + starts.getFirst().totalTicks());
                runtime.releaseCharge(author.player, true);
            } finally {
                clock.setGameTime(start);
            }

            helper.assertTrue(target.isRemoved() && data.assignments.isEmpty(), "The erase fixture did not commit the erase");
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
        helper.assertTrue(level.getChunkSource().chunkMap.entityMap.containsKey(author.getId()),
                "The fixture author must be registered with the native entity tracker");
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(author);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                        && stand.summon(author, power), "The fixture could not summon The World Over Heaven");
        return power.getSummonedStandEntity();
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
