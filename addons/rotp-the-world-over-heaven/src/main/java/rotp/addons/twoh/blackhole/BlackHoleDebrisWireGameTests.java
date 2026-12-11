package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.BlackHoleDebrisPayload;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.*;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleDebrisWireGameTests {
    private static final ResourceLocation DIMENSION = ResourceLocation.parse("test:compound/arena");
    private static final long TICK = 4_294_967_320L;
    private static final HoleView HOLE = new HoleView(new Vec3(30_000_000.125, -53.25, 15), -47.5F, -1,
            64, 3, 1.125F, 0.875F);
    private static final Motion STILL = Motion.quantize(Vec3.ZERO, Vec3.ZERO, false);

    private BlackHoleDebrisWireGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleDebrisWire")
    public static void blackHoleDebrisWireKeepsSnapshotsDeltasAndExactMaterial(GameTestHelper helper) {
        var sampled = Motion.quantize(new Vec3(-0.5 / 256, 9.75, 0.5 / 256),
                new Vec3(0.5 / 4096, -8, 0), true);
        helper.assertValueEqual(sampled.offset(), new Vec3(0, 9.75, 1.0 / 256), "BH_WIRE_POSITION_SCALE");
        helper.assertValueEqual(sampled.velocity(), new Vec3(1.0 / 4096, -8, 0), "BH_WIRE_VELOCITY_SCALE");
        var spawn = new Spawn(123, TICK - 3, 17,
                Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X),
                sampled, BlackHoleDebrisPayload.quantizeSize(0.75F), 0x92c5e71b, 32, 19);
        var springBack = new Removal(129, RemovalReason.COLLISION, STILL);
        var correction = new Correction(125, sampled, 18);
        var entries = new ArrayList<>(List.of(spawn));
        var snapshot = new Snapshot(HOLE, entries);
        entries.clear();
        var payloads = List.of(packet(snapshot), packet(new Snapshot(HOLE, List.of())),
                packet(new Delta(List.of(spawn), List.of(correction), List.of(springBack), 2)),
                packet(new Delta(List.of(), List.of(), List.of(), 0)), packet(new Detach()),
                packet(new End(EndReason.BURST)), packet(new End(EndReason.FIZZLE)), packet(new End(EndReason.ZEROED)));
        for (var payload : payloads) {
            roundTrip(helper, payload);
        }
        helper.assertValueEqual(snapshot.entries(), List.of(spawn), "BH_WIRE_IMMUTABLE_SNAPSHOT");
        helper.assertValueEqual(spawn.size(), 96, "BH_WIRE_SIZE_SCALE");
        helper.assertValueEqual(spawn.sizeInBlocks(), 0.75F, "BH_WIRE_SIZE_IN_BLOCKS");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleDebrisWire")
    public static void blackHoleDebrisWireCapsEntriesAndFrameBytes(GameTestHelper helper) {
        var entries = new ArrayList<Spawn>();
        var corrections = new ArrayList<Correction>();
        var removals = new ArrayList<Removal>();
        for (int i = 0; i < 24; i++) {
            entries.add(stone(i + 2));
            corrections.add(new Correction(i + 2, STILL, 11));
            removals.add(new Removal(i + 2, RemovalReason.EXPIRED, STILL));
        }
        roundTrip(helper, packet(new Snapshot(HOLE, entries)));
        roundTrip(helper, packet(new Delta(List.of(stone(0), stone(1)), corrections, List.of(), 0)));
        roundTrip(helper, packet(new Delta(List.of(stone(0), stone(1)), List.of(), removals, 0)));
        roundTrip(helper, new BlackHoleDebrisPayload(ResourceLocation.parse("m:" + "s".repeat(254)),
                Integer.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Integer.MAX_VALUE,
                false, false, new Snapshot(HOLE, entries)));

        int stoneId = Block.BLOCK_STATE_REGISTRY.getId(Blocks.STONE.defaultBlockState());
        rejects(helper, "BH_WIRE_SNAPSHOT_COUNT", buffer -> {
            rawSnapshot(buffer, 25);
            for (int id = 0; id < 25; id++) rawSpawn(buffer, id, stoneId, 32, 23);
        });
        rejects(helper, "BH_WIRE_DELTA_TOTAL", buffer -> {
            rawDelta(buffer, 2, 24, 1, 0);
            for (int id = 0; id < 2; id++) rawSpawn(buffer, id, stoneId, 32, 23);
            for (int id = 2; id < 26; id++) rawCorrection(buffer, id, 0);
            buffer.writeVarInt(26);
            buffer.writeByte(0);
            rawMotion(buffer, 0);
        });
        rejects(helper, "BH_WIRE_DELTA_BIRTH_COUNT", buffer -> {
            rawDelta(buffer, 3, 0, 0, 0);
            for (int id = 0; id < 3; id++) rawSpawn(buffer, id, stoneId, 32, 23);
        });
        rejects(helper, "BH_WIRE_TERRAIN_HINT_COUNT", buffer -> rawDelta(buffer, 0, 0, 0, 3));
        rejects(helper, "BH_WIRE_CORRUPT_COUNTS", buffer -> rawDelta(buffer, 255, 255, 255, 0));
        rejects(helper, "BH_WIRE_FRAME_BYTES", "Black hole debris packet exceeds byte limit", buffer -> {
            rawHeader(buffer, 3);
            buffer.writeZero(2049 - buffer.writerIndex());
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleDebrisWire")
    public static void blackHoleDebrisWireRejectsMalformedInput(GameTestHelper helper) {
        int stoneId = Block.BLOCK_STATE_REGISTRY.getId(Blocks.STONE.defaultBlockState());
        var payload = packet(new Snapshot(HOLE, List.of(stone(0))));
        var valid = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BlackHoleDebrisPayload.STREAM_CODEC.encode(valid, payload);
            for (int length = 0; length < valid.readableBytes(); length++) {
                rejects(helper, "BH_WIRE_TRUNCATED_" + length, new FriendlyByteBuf(valid.slice(0, length)), null);
            }
        } finally {
            valid.release();
        }
        rejects(helper, "BH_WIRE_WRONG_VERSION", buffer -> {
            rawHeader(buffer, 3);
            buffer.setByte(0, 2);
        });
        rejects(helper, "BH_WIRE_BAD_KIND", buffer -> rawHeader(buffer, 8));
        rejects(helper, "BH_WIRE_TRAILING", buffer -> {
            rawHeader(buffer, 3);
            buffer.writeByte(0);
        });
        rejects(helper, "BH_WIRE_BAD_DIMENSION", buffer -> dimensionHeader(buffer, "invalid/é"));
        rejects(helper, "BH_WIRE_NONCANONICAL_DIMENSION", buffer -> dimensionHeader(buffer, "overworld"));
        rejects(helper, "BH_WIRE_NONCANONICAL_VARINT", buffer -> {
            dimensionHeader(buffer, DIMENSION.toString());
            buffer.writeByte(0x80);
            buffer.writeByte(0);
            rawHeaderTail(buffer, 3);
        });
        rejects(helper, "BH_WIRE_NEGATIVE_VARINT", buffer -> {
            dimensionHeader(buffer, DIMENSION.toString());
            buffer.writeVarInt(-1);
            rawHeaderTail(buffer, 3);
        });
        rejects(helper, "BH_WIRE_HEADER_FLAGS", buffer -> {
            rawHeader(buffer, 3);
            buffer.setByte(buffer.writerIndex() - 2, 0x80);
        });
        rejects(helper, "BH_WIRE_BAD_END_REASON", buffer -> {
            rawHeader(buffer, 2);
            buffer.writeByte(8);
        });
        rejects(helper, "BH_WIRE_NONFINITE_CENTER", buffer -> rawSnapshot(buffer, 0, Double.NaN));
        rejects(helper, "BH_WIRE_UNKNOWN_STATE", buffer -> {
            rawSnapshot(buffer, 1);
            rawSpawn(buffer, 0, Integer.MAX_VALUE, 32, 23);
        });
        rejects(helper, "BH_WIRE_BAD_LIFETIME", buffer -> {
            rawSnapshot(buffer, 1);
            rawSpawn(buffer, 0, stoneId, 32, 33);
        });
        rejects(helper, "BH_WIRE_DUPLICATE_IDS", buffer -> {
            rawDelta(buffer, 1, 1, 0, 0);
            rawSpawn(buffer, 8, stoneId, 32, 23);
            rawCorrection(buffer, 8, 0);
        });
        rejects(helper, "BH_WIRE_MOTION_FLAGS", buffer -> {
            rawDelta(buffer, 0, 1, 0, 0);
            rawCorrection(buffer, 8, 2);
        });
        helper.succeed();
    }

    private static BlackHoleDebrisPayload packet(Body body) {
        return new BlackHoleDebrisPayload(DIMENSION, 37, 4_294_967_311L, 4_294_967_317L, TICK, 20, true, true,
                body);
    }

    private static Spawn stone(int id) {
        return new Spawn(id, TICK - 1, 18, Blocks.STONE.defaultBlockState(), STILL, 100, id * 65_537, 32, 23);
    }

    private static void rawHeader(FriendlyByteBuf buffer, int kind) {
        dimensionHeader(buffer, DIMENSION.toString());
        buffer.writeVarInt(37);
        rawHeaderTail(buffer, kind);
    }

    private static void dimensionHeader(FriendlyByteBuf buffer, String dimension) {
        buffer.writeByte(1);
        buffer.writeUtf(dimension);
    }

    private static void rawHeaderTail(FriendlyByteBuf buffer, int kind) {
        buffer.writeVarLong(4_294_967_311L);
        buffer.writeVarLong(4_294_967_317L);
        buffer.writeVarLong(TICK);
        buffer.writeVarInt(20);
        buffer.writeByte(3);
        buffer.writeByte(kind);
    }

    private static void rawSnapshot(FriendlyByteBuf buffer, int count) {
        rawSnapshot(buffer, count, HOLE.center().x);
    }

    private static void rawSnapshot(FriendlyByteBuf buffer, int count, double centerX) {
        rawHeader(buffer, 0);
        buffer.writeDouble(centerX);
        buffer.writeDouble(HOLE.center().y);
        buffer.writeDouble(HOLE.center().z);
        buffer.writeFloat(HOLE.yaw());
        buffer.writeByte(HOLE.spin());
        buffer.writeFloat(HOLE.pullRadius());
        buffer.writeFloat(HOLE.coreRadius());
        buffer.writeFloat(HOLE.captureRadius());
        buffer.writeFloat(HOLE.strength());
        buffer.writeByte(count);
    }

    private static void rawDelta(FriendlyByteBuf buffer, int spawned, int corrected, int removed, int hints) {
        rawHeader(buffer, 1);
        buffer.writeByte(spawned);
        buffer.writeByte(corrected);
        buffer.writeByte(removed);
        buffer.writeByte(hints);
    }

    private static void rawSpawn(FriendlyByteBuf buffer, int id, int state, int lifetime, int remaining) {
        buffer.writeVarInt(id);
        buffer.writeVarLong(TICK - 1);
        buffer.writeVarInt(18);
        buffer.writeVarInt(state);
        rawMotion(buffer, 0);
        buffer.writeByte(100);
        buffer.writeInt(0x92c5e71b);
        buffer.writeByte(lifetime);
        buffer.writeByte(remaining);
    }

    private static void rawCorrection(FriendlyByteBuf buffer, int id, int flags) {
        buffer.writeVarInt(id);
        rawMotion(buffer, flags);
        buffer.writeByte(22);
    }

    private static void rawMotion(FriendlyByteBuf buffer, int flags) {
        buffer.writeZero(12);
        buffer.writeByte(flags);
    }

    private static void roundTrip(GameTestHelper helper, BlackHoleDebrisPayload payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BlackHoleDebrisPayload.STREAM_CODEC.encode(buffer, payload);
            helper.assertTrue(buffer.readableBytes() < 2048, "BH_WIRE_VALID_PACKET_SIZE");
            helper.assertValueEqual(BlackHoleDebrisPayload.STREAM_CODEC.decode(buffer), payload, "BH_WIRE_ROUND_TRIP");
            helper.assertTrue(!buffer.isReadable(), "BH_WIRE_UNREAD_BYTES");
        } finally {
            buffer.release();
        }
    }

    private static void rejects(GameTestHelper helper, String label, Consumer<FriendlyByteBuf> write) {
        rejects(helper, label, null, write);
    }

    private static void rejects(GameTestHelper helper, String label, String message, Consumer<FriendlyByteBuf> write) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            write.accept(buffer);
            rejects(helper, label, buffer, message);
        } finally {
            buffer.release();
        }
    }

    private static void rejects(GameTestHelper helper, String label, FriendlyByteBuf buffer, String message) {
        try {
            BlackHoleDebrisPayload.STREAM_CODEC.decode(buffer);
            helper.fail(label);
        } catch (DecoderException expected) {
            if (message != null) {
                helper.assertValueEqual(expected.getMessage(), message, label);
            }
        }
    }
}
