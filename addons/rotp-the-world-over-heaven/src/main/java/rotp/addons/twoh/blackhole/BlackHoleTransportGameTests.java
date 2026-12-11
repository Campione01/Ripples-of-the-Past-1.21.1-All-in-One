package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.bundle.PacketAndPayloadAcceptor;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.net.BlackHoleFxPayload;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleTransportGameTests {
    private BlackHoleTransportGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHolePackets")
    public static void blackHolePairingKeepsTheCentreYawAndRuntimeState(GameTestHelper helper) {
        var level = helper.getLevel();
        var viewer = new TwohMockPlayer(helper);
        Vec3 centre = helper.absoluteVec(new Vec3(1.25, 2.5, 1.75));
        float heading = 112.5F;
        var hole = BlackHoleEntity.create(level, viewer, centre, heading, 16, 3);
        var pig = EntityType.PIG.create(level);
        try {
            helper.assertTrue(!hole.ending() && hole.age() == 0 && hole.collapseLeft() == 0,
                    "A new black hole must start active");
            hole.setAge(37);
            hole.beginEnding(4);
            hole.setCollapseLeft(2);
            var tracker = new ServerEntity(level, hole, hole.getType().updateInterval(), hole.getType().trackDeltas(),
                    ignored -> {});
            List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
            tracker.sendPairingData(viewer, new PacketAndPayloadAcceptor<>(packets::add));

            var spawn = roundTrip(level, ClientboundAddEntityPacket.STREAM_CODEC,
                    (ClientboundAddEntityPacket) packets.getFirst());
            helper.assertValueEqual(BuiltInRegistries.ENTITY_TYPE.getKey(spawn.getType()),
                    TheWorldOverHeavenAddon.id("black_hole"), "Black hole entity in the spawn packet");
            var replica = (BlackHoleEntity) spawn.getType().create(level);
            replica.recreateFromPacket(spawn);
            var metadata = packets.stream().filter(ClientboundSetEntityDataPacket.class::isInstance)
                    .map(ClientboundSetEntityDataPacket.class::cast).findFirst().orElseThrow();
            replica.getEntityData().assignValues(roundTrip(level, ClientboundSetEntityDataPacket.STREAM_CODEC,
                    metadata).packedItems());

            helper.assertTrue(replica.position().distanceToSqr(centre) < 0.000001
                    && Math.abs(Mth.wrapDegrees(replica.getYRot() - heading)) < 1.41F,
                    "Pairing changed the black hole's centre or casting heading");
            helper.assertTrue(replica.ownerId() == viewer.getId() && replica.age() == 37
                    && replica.pullRadius() == 16 && replica.coreRadius() == 3 && replica.ending()
                    && replica.collapseLeft() == 2,
                    "Pairing lost the black hole's owner, age, radii or collapse phase");
            helper.assertTrue(hole.getType().clientTrackingRange() * 16 >= 64, "Tracking range is below 64 blocks");
            helper.assertTrue(!hole.shouldBeSaved() && !hole.isPickable() && !hole.isPushable()
                    && !hole.canCollideWith(pig) && !pig.startRiding(hole)
                    && !hole.hurt(level.damageSources().generic(), 5), "Black hole behaves as a physical vessel");
        } finally {
            hole.discard();
            pig.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHolePackets")
    public static void blackHolePayloadKeepsTimingRefusalsAndDistinctEndReasons(GameTestHelper helper) {
        var level = helper.getLevel();
        var point = new Vec3(14.5, 65, 23.25);
        var swallow = new BlackHoleFxPayload.Swallow(point, "block");
        var payloads = List.of(
                new BlackHoleFxPayload("CHARGE", 10, 11, -1, 4_294_967_310L, 40, List.of(), "", null,
                        false, 0, "", 0),
                new BlackHoleFxPayload("AIM", 10, 11, -1, 0, 0, List.of(), "", point,
                        true, Float.POSITIVE_INFINITY, "NOT_LOADED", 0),
                new BlackHoleFxPayload("REFUSED", 10, 11, -1, 0, 0, List.of(), "", null,
                        false, 0, "NO_SOULS", 925),
                new BlackHoleFxPayload("SWALLOW", 10, 11, 12, 0, 0, Collections.nCopies(8, swallow), "", null,
                        false, 0, "", 0),
                new BlackHoleFxPayload("END", 10, 11, 12, 0, 0, List.of(), "FIZZLE", null, false, 0, "", 0),
                new BlackHoleFxPayload("END", 10, 11, 12, 0, 0, List.of(), "ZEROED", null, false, 0, "", 0));
        for (var payload : payloads) {
            helper.assertValueEqual(roundTrip(level, BlackHoleFxPayload.STREAM_CODEC, payload), payload,
                    "Black hole packet round trip");
        }
        var overflow = new BlackHoleFxPayload("SWALLOW", 10, 11, 12, 0, 0, Collections.nCopies(9, swallow),
                "", null, false, 0, "", 0);
        boolean refused = false;
        try {
            roundTrip(level, BlackHoleFxPayload.STREAM_CODEC, overflow);
        } catch (RuntimeException failure) {
            refused = true;
        }
        helper.assertTrue(refused, "SWALLOW accepted more than eight positions");
        helper.succeed();
    }

    private static <T> T roundTrip(ServerLevel level, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T packet) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
        try {
            codec.encode(buffer, packet);
            return codec.decode(buffer);
        } finally {
            buffer.release();
        }
    }
}
