package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.GameTestChunkTickets;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.NailEntity;
import rotp.core.gametest.GameTestChunkSending;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskExecutionTrackingGameTests {
    private TuskExecutionTrackingGameTests() {}

    @GameTest(template = "empty", batch = "tusk_execution_tracking", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void expiredExecutionPairsAct4AtTheRider(GameTestHelper helper) {
        BlockPos start = helper.absolutePos(BlockPos.ZERO);
        var tickets = GameTestChunkTickets.aroundOrigin(helper);
        tickets.coverBox(start.getX(), start.getZ(), start.getX(), start.getZ() + 64);
        tickets.whenTicking(() -> {}, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskRecallView");
            var user = fixture.owner;
            var stand = fixture.stand();
            var trackers = fixture.level.getChunkSource().chunkMap.entityMap;

            // Leave the projectile stationary while the real tracker samples the distant flight position.
            var nail = new NailEntity(user, fixture.level);
            nail.setInfiniteNail(true, true);
            nail.setExecutionNail(true, true);
            nail.setPos(fixture.feet.add(0, 2, 64));
            nail.tickCount = nail.ticksLifespan() - 2;
            stand.attachNailCarrier(nail);
            stand.setPos(nail.position());
            TuskAct4NailGameTests.onFinish(helper, nail::discard);
            helper.runAfterDelay(2, () -> {
                user.setChunkTrackingView(ChunkTrackingView.of(user.chunkPosition(), 2));
                GameTestChunkSending.markSentAround(user);
                trackers.get(stand.getId()).updatePlayer(user);
                helper.assertTrue(stand.carriesNail(nail) && !GameTestChunkSending.tracks(user, stand),
                        "Setup must leave the ridden Stand outside the owner's tracked chunks");
                spawns(fixture, stand.getId());

                stand.expireNailRide(user);
                // ChunkMap updates viewers before it sends the next movement delta.
                trackers.get(stand.getId()).updatePlayer(user);
                GameTestChunkSending.assertTracks(helper, user, stand, "recalled ACT4");
                var received = spawns(fixture, stand.getId());
                helper.assertTrue(received.size() == 1, "Expected one ACT4 pairing on recall, got " + received.size());
                var spawn = received.getFirst();
                var at = new Vec3(spawn.getX(), spawn.getY(), spawn.getZ());
                helper.assertTrue(fixture.stand() == stand && spawn.getUUID().equals(stand.getUUID())
                                && spawn.getData() == user.getId() && at.distanceToSqr(user.position()) < 4
                                && !stand.isNailModelHidden(),
                        "ACT4 must spawn beside its owner without a distant interpolation step, got " + at);
                helper.succeed();
            });
        });
    }

    private static List<ClientboundAddEntityPacket> spawns(TuskFixture fixture, int entityId) {
        List<ClientboundAddEntityPacket> found = new ArrayList<>();
        fixture.channel.flushOutbound();
        for (Object packet = fixture.channel.readOutbound(); packet != null; packet = fixture.channel.readOutbound()) {
            if (packet instanceof ClientboundBundlePacket bundle) {
                for (var part : bundle.subPackets()) {
                    if (part instanceof ClientboundAddEntityPacket spawn && spawn.getId() == entityId) {
                        found.add(spawn);
                    }
                }
            } else if (packet instanceof ClientboundAddEntityPacket spawn && spawn.getId() == entityId) {
                found.add(spawn);
            }
        }
        return found;
    }
}
