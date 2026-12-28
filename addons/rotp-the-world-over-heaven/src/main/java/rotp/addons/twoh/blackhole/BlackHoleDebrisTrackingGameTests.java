package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.net.BlackHoleDebrisPayload;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Body;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Detach;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.End;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.EndReason;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Snapshot;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Spawn;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleDebrisTrackingGameTests {
    private BlackHoleDebrisTrackingGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleDebrisTracking", timeoutTicks = 80)
    public static void blackHoleDebrisTrackingResnapshotsLateAndReturningViewers(GameTestHelper helper) {
        new TrackingFixture(helper).run();
    }

    private static final class TrackingFixture implements GameTestListener {
        private static final BlockState TERRAIN = Blocks.PODZOL.defaultBlockState().setValue(SnowyDirtBlock.SNOWY, true);

        private final GameTestHelper helper;
        private final Vec3 centre;
        private final Vec3 near;
        private final Vec3 far;
        private final BlockPos target;
        private final BlockState previousTerrain;
        private final TwohMockPlayer owner;
        private final RecordingViewer viewer;
        private final RecordingViewer legacyViewer;
        private BlackHoleEntity hole;
        private BlackHoleDebrisPayload first;
        private BlackHoleDebrisPayload detach;
        private BlackHoleDebrisPayload reentry;
        private Spawn initialFragment;

        private TrackingFixture(GameTestHelper helper) {
            this.helper = helper;
            centre = helper.absoluteVec(new Vec3(1.5, 9.5, 1.5));
            near = centre.add(0, 32, 0);
            far = centre.add(0, 80, 0);
            target = BlockPos.containing(centre).east(3);
            previousTerrain = helper.getLevel().getBlockState(target);
            owner = new TwohMockPlayer(helper);
            viewer = new RecordingViewer(helper, "twoh-debris-v1", far, true);
            legacyViewer = new RecordingViewer(helper, "twoh-debris-old", near, false);
            helper.testInfo.addListener(this);
        }

        private void run() {
            var level = helper.getLevel();
            helper.assertTrue(level.getBlockState(target).isAir(), "BH_TRACK_FIXTURE_AIR");
            level.setBlockAndUpdate(target, TERRAIN);
            helper.assertValueEqual(level.getBlockState(target), TERRAIN, "BH_TRACK_FIXTURE_STATE");
            level.addNewPlayer(viewer);
            level.addNewPlayer(legacyViewer);
            TwohTestIsolation.of(helper).guard(viewer, legacyViewer);
            helper.assertTrue(level.players().containsAll(List.of(viewer, legacyViewer)), "BH_TRACK_FIXTURE_PLAYERS");
            helper.assertTrue(viewer.connection.hasChannel(BlackHoleDebrisPayload.TYPE)
                    && !legacyViewer.connection.hasChannel(BlackHoleDebrisPayload.TYPE), "BH_TRACK_FIXTURE_CHANNELS");

            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(owner);
            power.setStand(type);
            helper.assertTrue(type.summon(owner, power), "BH_TRACK_FIXTURE_SUMMON");
            TwohSoulEnergy.set(owner, 2_000);
            var refusal = BlackHoleRuntime.open(owner, power.getSummonedStandEntity(),
                    new BlackHoleAim.Target(centre, false, 10), 23.0F);
            helper.assertTrue(refusal == null, "BH_TRACK_FIXTURE_OPEN " + refusal);
            hole = BlackHoleRuntime.find(owner).hole;

            helper.startSequence()
                    .thenWaitUntil(() -> helper.assertTrue(level.getBlockState(target).isAir(), "BH_TRACK_TERRAIN_COMMIT"))
                    .thenExecute(() -> {
                        helper.assertTrue(viewer.packetsFor(hole).isEmpty(), "BH_TRACK_NO_PACKETS_OUTSIDE_RANGE");
                        viewer.setPos(near);
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        first = expect(0, Snapshot.class, "BH_TRACK_LATE_SNAPSHOT");
                        var snapshot = (Snapshot) first.body();
                        var entries = snapshot.entries();
                        helper.assertValueEqual(entries.size(), 1, "BH_TRACK_LATE_SNAPSHOT_ENTRY_COUNT");
                        initialFragment = entries.getFirst();
                        helper.assertValueEqual(initialFragment.state(), TERRAIN, "BH_TRACK_EXACT_ORIGINAL_STATE");
                        helper.assertValueEqual(snapshot.hole().center(), centre, "BH_TRACK_SNAPSHOT_CENTER");
                        helper.assertValueEqual(snapshot.hole().yaw(), 23.0F, "BH_TRACK_SNAPSHOT_YAW");
                        helper.assertValueEqual(first.dimension(), level.dimension().location(), "BH_TRACK_SNAPSHOT_DIMENSION");
                        helper.assertTrue(first.generation() > 0 && initialFragment.birthAge() < first.age()
                                && initialFragment.birthTick() < first.serverTick(), "BH_TRACK_LATE_NEWER_THAN_BIRTH");
                        viewer.setPos(far);
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        detach = expect(1, Detach.class, "BH_TRACK_RANGE_DETACH");
                        assertNewer(first, detach, "BH_TRACK_DETACH_WATERMARK");
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        helper.assertValueEqual(viewer.packetsFor(hole).size(), 2, "BH_TRACK_NO_DELTA_WHILE_DETACHED");
                        viewer.setPos(near);
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        reentry = expect(2, Snapshot.class, "BH_TRACK_REENTRY_SNAPSHOT");
                        assertNewer(detach, reentry, "BH_TRACK_REENTRY_WATERMARK");
                        var entries = ((Snapshot) reentry.body()).entries();
                        helper.assertValueEqual(entries.size(), 1, "BH_TRACK_REENTRY_SNAPSHOT_ENTRY_COUNT");
                        var returning = entries.getFirst();
                        helper.assertTrue(returning.id() == initialFragment.id()
                                && returning.birthTick() == initialFragment.birthTick()
                                && returning.rotationSeed() == initialFragment.rotationSeed()
                                && returning.remaining() < initialFragment.remaining(), "BH_TRACK_REENTRY_PRESERVES_IDENTITY");
                        helper.assertTrue(BlackHoleRuntime.zero(hole), "BH_TRACK_ZERO_COMPLETES");
                        var end = expect(3, End.class, "BH_TRACK_VIEWER_END");
                        assertNewer(reentry, end, "BH_TRACK_END_WATERMARK");
                        helper.assertValueEqual(((End) end.body()).reason(), EndReason.ZEROED, "BH_TRACK_END_REASON");
                        helper.assertTrue(hole.isRemoved(), "BH_TRACK_ENDED_ENTITY");
                    })
                    .thenIdle(1)
                    .thenExecute(() -> {
                        helper.assertValueEqual(viewer.packetsFor(hole).size(), 4, "BH_TRACK_NO_PACKETS_AFTER_END");
                        helper.assertTrue(legacyViewer.packetsFor(hole).isEmpty(), "BH_TRACK_NO_UNNEGOTIATED_PACKETS");
                    })
                    .thenSucceed();
        }

        private BlackHoleDebrisPayload expect(int index, Class<? extends Body> kind, String label) {
            var packets = viewer.packetsFor(hole);
            helper.assertTrue(packets.size() == index + 1 && kind.isInstance(packets.get(index).body()), label);
            return packets.get(index);
        }

        private void assertNewer(BlackHoleDebrisPayload before, BlackHoleDebrisPayload after, String label) {
            helper.assertTrue(after.generation() == before.generation() && after.sequence() > before.sequence()
                    && after.serverTick() >= before.serverTick(), label);
        }

        private void close() {
            if (hole != null) BlackHoleRuntime.zero(hole);
            viewer.close();
            legacyViewer.close();
            helper.getLevel().setBlockAndUpdate(target, previousTerrain);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }

    private static final class RecordingViewer extends ServerPlayer {
        private final EmbeddedChannel channel;
        private final List<BlackHoleDebrisPayload> packets = new ArrayList<>();

        private RecordingViewer(GameTestHelper helper, String name, Vec3 pos, boolean negotiated) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name),
                    ClientInformation.createDefault());
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public boolean hasChannel(ResourceLocation id) {
                    return negotiated && BlackHoleDebrisPayload.TYPE.id().equals(id);
                }

                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof BlackHoleDebrisPayload debris) {
                        packets.add(debris);
                    }
                }
            };
            setPos(pos);
            setNoGravity(true);
        }

        private List<BlackHoleDebrisPayload> packetsFor(BlackHoleEntity hole) {
            return packets.stream().filter(packet -> packet.holeId() == hole.getId()).toList();
        }

        private void close() {
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
