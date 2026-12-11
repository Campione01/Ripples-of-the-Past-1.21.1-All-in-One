package rotp.addons.twoh.net;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record BlackHoleDebrisPayload(ResourceLocation dimension, int holeId, long generation, long sequence,
        long serverTick, int age, boolean frozen, boolean ending, Body body) implements CustomPacketPayload {
    public static final Type<BlackHoleDebrisPayload> TYPE =
            new Type<>(TheWorldOverHeavenAddon.id("black_hole_debris"));
    public static final String NETWORK_VERSION = "black-hole-debris-1";
    public static final int WIRE_VERSION = 1;
    public static final int MAX_BYTES = 2048;
    public static final int MAX_DIMENSION_BYTES = 256;
    public static final int MAX_SNAPSHOT_ENTRIES = 24;
    public static final int MAX_DELTA_ENTRIES = 26;
    public static final int MAX_SPAWN_ENTRIES = 2;
    public static final int MAX_LIFETIME = 32;
    public static final int POSITION_SCALE = 256;
    public static final int VELOCITY_SCALE = 4096;
    public static final int SIZE_SCALE = 128;

    private static final int SNAPSHOT = 0;
    private static final int DELTA = 1;
    private static final int END = 2;
    private static final int DETACH = 3;
    private static final RemovalReason[] REMOVAL_REASONS = RemovalReason.values();
    private static final EndReason[] END_REASONS = EndReason.values();

    public static final StreamCodec<FriendlyByteBuf, BlackHoleDebrisPayload> STREAM_CODEC =
            StreamCodec.of(BlackHoleDebrisPayload::encode, BlackHoleDebrisPayload::decode);

    public BlackHoleDebrisPayload {
        int dimensionLength = Objects.requireNonNull(dimension).toString().length();
        if (dimensionLength > MAX_DIMENSION_BYTES || dimension.getPath().isEmpty() || holeId < 0 || generation <= 0
                || sequence < 0 || serverTick < 0 || age < 0) {
            throw new IllegalArgumentException("Invalid black hole debris header");
        }
        List<Spawn> samples = switch (Objects.requireNonNull(body)) {
            case Snapshot snapshot -> snapshot.entries();
            case Delta delta -> delta.spawned();
            case End end -> List.of();
            case Detach detach -> List.of();
        };
        for (Spawn sample : samples) {
            if (sample.birthTick() > serverTick || sample.birthAge() > age) {
                throw new IllegalArgumentException("Black hole debris sample precedes its birth");
            }
        }
    }

    public sealed interface Body permits Snapshot, Delta, End, Detach {}

    public record Snapshot(HoleView hole, List<Spawn> entries) implements Body {
        public Snapshot {
            Objects.requireNonNull(hole);
            if (entries.size() > MAX_SNAPSHOT_ENTRIES) {
                throw new IllegalArgumentException("Too many black hole debris snapshot entries");
            }
            entries = List.copyOf(entries);
            var ids = new HashSet<Integer>();
            entries.forEach(entry -> requireUniqueId(ids, entry.id()));
        }
    }

    public record Delta(List<Spawn> spawned, List<Correction> corrected, List<Removal> removed,
            int terrainHints) implements Body {
        public Delta {
            checkDeltaCounts(spawned.size(), corrected.size(), removed.size(), terrainHints);
            spawned = List.copyOf(spawned);
            corrected = List.copyOf(corrected);
            removed = List.copyOf(removed);
            var ids = new HashSet<Integer>();
            spawned.forEach(entry -> requireUniqueId(ids, entry.id()));
            corrected.forEach(entry -> requireUniqueId(ids, entry.id()));
            removed.forEach(entry -> requireUniqueId(ids, entry.id()));
        }
    }

    public record End(EndReason reason) implements Body {
        public End {
            Objects.requireNonNull(reason);
        }
    }

    public record Detach() implements Body {}

    // These declaration orders are part of wire version 1.
    public enum EndReason { BURST, FIZZLE, ZEROED }

    public enum RemovalReason { CAPTURED, COLLISION, EXPIRED, UNLOADED, BUDGET, INVALID }

    public record HoleView(Vec3 center, float yaw, int spin, float pullRadius, float coreRadius,
            float captureRadius, float strength) {
        public HoleView {
            if (!finite(center) || !Float.isFinite(yaw) || (spin != -1 && spin != 1)
                    || !nonnegativeFinite(pullRadius) || !nonnegativeFinite(coreRadius)
                    || !nonnegativeFinite(captureRadius) || !nonnegativeFinite(strength)) {
                throw new IllegalArgumentException("Invalid black hole debris field");
            }
        }
    }

    public record Spawn(int id, long birthTick, int birthAge, BlockState state, Motion motion, int size,
            int rotationSeed, int lifetime, int remaining) {
        public Spawn {
            Objects.requireNonNull(state);
            Objects.requireNonNull(motion);
            if (id < 0 || birthTick < 0 || birthAge < 0 || state.isAir() || size <= 0 || size > 255
                    || lifetime <= 0 || lifetime > MAX_LIFETIME || remaining <= 0 || remaining > lifetime) {
                throw new IllegalArgumentException("Invalid black hole debris spawn");
            }
        }

        public float sizeInBlocks() {
            return (float) size / SIZE_SCALE;
        }
    }

    public record Correction(int id, Motion motion, int remaining) {
        public Correction {
            Objects.requireNonNull(motion);
            if (id < 0 || remaining <= 0 || remaining > MAX_LIFETIME) {
                throw new IllegalArgumentException("Invalid black hole debris correction");
            }
        }
    }

    public record Removal(int id, RemovalReason reason, Motion motion) {
        public Removal {
            Objects.requireNonNull(reason);
            Objects.requireNonNull(motion);
            if (id < 0) {
                throw new IllegalArgumentException("Invalid black hole debris removal");
            }
        }
    }

    public record Motion(short x, short y, short z, short vx, short vy, short vz, boolean frozen) {
        public static Motion quantize(Vec3 offset, Vec3 velocity, boolean frozen) {
            return new Motion(fixed(offset.x, POSITION_SCALE), fixed(offset.y, POSITION_SCALE),
                    fixed(offset.z, POSITION_SCALE), fixed(velocity.x, VELOCITY_SCALE),
                    fixed(velocity.y, VELOCITY_SCALE), fixed(velocity.z, VELOCITY_SCALE), frozen);
        }

        public Vec3 offset() {
            return new Vec3((double) x / POSITION_SCALE, (double) y / POSITION_SCALE, (double) z / POSITION_SCALE);
        }

        public Vec3 velocity() {
            return new Vec3((double) vx / VELOCITY_SCALE, (double) vy / VELOCITY_SCALE, (double) vz / VELOCITY_SCALE);
        }
    }

    public static int quantizeSize(float blocks) {
        int size = Math.round(blocks * SIZE_SCALE);
        if (!Float.isFinite(blocks) || size <= 0 || size > 255) {
            throw new IllegalArgumentException("Black hole debris size is outside wire range");
        }
        return size;
    }

    @Override
    public Type<BlackHoleDebrisPayload> type() {
        return TYPE;
    }

    private static void encode(FriendlyByteBuf buffer, BlackHoleDebrisPayload packet) {
        int start = buffer.writerIndex();
        buffer.writeByte(WIRE_VERSION);
        buffer.writeUtf(packet.dimension().toString(), MAX_DIMENSION_BYTES);
        buffer.writeVarInt(packet.holeId());
        buffer.writeVarLong(packet.generation());
        buffer.writeVarLong(packet.sequence());
        buffer.writeVarLong(packet.serverTick());
        buffer.writeVarInt(packet.age());
        buffer.writeByte((packet.frozen() ? 1 : 0) | (packet.ending() ? 2 : 0));
        switch (packet.body()) {
            case Snapshot snapshot -> {
                buffer.writeByte(SNAPSHOT);
                writeHole(buffer, snapshot.hole());
                buffer.writeByte(snapshot.entries().size());
                snapshot.entries().forEach(entry -> writeSpawn(buffer, entry));
            }
            case Delta delta -> {
                buffer.writeByte(DELTA);
                buffer.writeByte(delta.spawned().size());
                buffer.writeByte(delta.corrected().size());
                buffer.writeByte(delta.removed().size());
                buffer.writeByte(delta.terrainHints());
                for (Spawn entry : delta.spawned()) {
                    writeSpawn(buffer, entry);
                }
                for (Correction entry : delta.corrected()) {
                    buffer.writeVarInt(entry.id());
                    writeMotion(buffer, entry.motion());
                    buffer.writeByte(entry.remaining());
                }
                for (Removal entry : delta.removed()) {
                    buffer.writeVarInt(entry.id());
                    buffer.writeByte(entry.reason().ordinal());
                    writeMotion(buffer, entry.motion());
                }
            }
            case End end -> {
                buffer.writeByte(END);
                buffer.writeByte(end.reason().ordinal());
            }
            case Detach detach -> buffer.writeByte(DETACH);
        }
        if (buffer.writerIndex() - start > MAX_BYTES) {
            throw new IllegalArgumentException("Black hole debris packet exceeds byte limit");
        }
    }

    private static BlackHoleDebrisPayload decode(FriendlyByteBuf buffer) {
        if (buffer.readableBytes() > MAX_BYTES) {
            throw new DecoderException("Black hole debris packet exceeds byte limit");
        }
        try {
            if (buffer.readUnsignedByte() != WIRE_VERSION) {
                throw new DecoderException("Unknown black hole debris version");
            }
            int dimensionLength = readVarInt(buffer);
            if (dimensionLength == 0 || dimensionLength > MAX_DIMENSION_BYTES) {
                throw new DecoderException("Invalid black hole debris dimension length");
            }
            String dimensionName = buffer.readCharSequence(dimensionLength, StandardCharsets.US_ASCII).toString();
            ResourceLocation dimension = ResourceLocation.tryParse(dimensionName);
            if (dimension == null || dimension.getPath().isEmpty() || !dimension.toString().equals(dimensionName)) {
                throw new DecoderException("Invalid black hole debris dimension");
            }
            int holeId = readVarInt(buffer);
            long generation = readVarLong(buffer);
            long sequence = readVarLong(buffer);
            long serverTick = readVarLong(buffer);
            int age = readVarInt(buffer);
            int flags = buffer.readUnsignedByte();
            if ((flags & ~3) != 0) {
                throw new DecoderException("Unknown black hole debris flags");
            }
            Body body = switch (buffer.readUnsignedByte()) {
                case SNAPSHOT -> readSnapshot(buffer);
                case DELTA -> readDelta(buffer);
                case END -> new End(readReason(buffer, END_REASONS));
                case DETACH -> new Detach();
                default -> throw new DecoderException("Unknown black hole debris packet kind");
            };
            if (buffer.isReadable()) {
                throw new DecoderException("Trailing black hole debris bytes");
            }
            return new BlackHoleDebrisPayload(dimension, holeId, generation, sequence, serverTick, age,
                    (flags & 1) != 0, (flags & 2) != 0, body);
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new DecoderException("Malformed black hole debris packet", ex);
        }
    }

    private static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        var hole = new HoleView(new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                buffer.readFloat(), buffer.readByte(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat());
        int count = buffer.readUnsignedByte();
        if (count > MAX_SNAPSHOT_ENTRIES) {
            throw new DecoderException("Too many black hole debris snapshot entries");
        }
        return new Snapshot(hole, readSpawns(buffer, count));
    }

    private static Delta readDelta(FriendlyByteBuf buffer) {
        int spawnCount = buffer.readUnsignedByte();
        int correctionCount = buffer.readUnsignedByte();
        int removalCount = buffer.readUnsignedByte();
        int terrainHints = buffer.readUnsignedByte();
        checkDeltaCounts(spawnCount, correctionCount, removalCount, terrainHints);
        var spawned = readSpawns(buffer, spawnCount);
        var corrected = new ArrayList<Correction>(correctionCount);
        for (int i = 0; i < correctionCount; i++) {
            corrected.add(new Correction(readVarInt(buffer), readMotion(buffer), buffer.readUnsignedByte()));
        }
        var removed = new ArrayList<Removal>(removalCount);
        for (int i = 0; i < removalCount; i++) {
            removed.add(new Removal(readVarInt(buffer), readReason(buffer, REMOVAL_REASONS), readMotion(buffer)));
        }
        return new Delta(spawned, corrected, removed, terrainHints);
    }

    private static List<Spawn> readSpawns(FriendlyByteBuf buffer, int count) {
        var entries = new ArrayList<Spawn>(count);
        for (int i = 0; i < count; i++) {
            int id = readVarInt(buffer);
            long birthTick = readVarLong(buffer);
            int birthAge = readVarInt(buffer);
            int stateId = readVarInt(buffer);
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(stateId);
            if (state == null) {
                throw new DecoderException("Unknown black hole debris block state");
            }
            entries.add(new Spawn(id, birthTick, birthAge, state, readMotion(buffer), buffer.readUnsignedByte(),
                    buffer.readInt(), buffer.readUnsignedByte(), buffer.readUnsignedByte()));
        }
        return entries;
    }

    private static void writeHole(FriendlyByteBuf buffer, HoleView hole) {
        buffer.writeDouble(hole.center().x);
        buffer.writeDouble(hole.center().y);
        buffer.writeDouble(hole.center().z);
        buffer.writeFloat(hole.yaw());
        buffer.writeByte(hole.spin());
        buffer.writeFloat(hole.pullRadius());
        buffer.writeFloat(hole.coreRadius());
        buffer.writeFloat(hole.captureRadius());
        buffer.writeFloat(hole.strength());
    }

    private static void writeSpawn(FriendlyByteBuf buffer, Spawn entry) {
        int stateId = Block.BLOCK_STATE_REGISTRY.getId(entry.state());
        if (stateId < 0) {
            throw new IllegalArgumentException("Unregistered black hole debris block state");
        }
        buffer.writeVarInt(entry.id());
        buffer.writeVarLong(entry.birthTick());
        buffer.writeVarInt(entry.birthAge());
        buffer.writeVarInt(stateId);
        writeMotion(buffer, entry.motion());
        buffer.writeByte(entry.size());
        buffer.writeInt(entry.rotationSeed());
        buffer.writeByte(entry.lifetime());
        buffer.writeByte(entry.remaining());
    }

    private static Motion readMotion(FriendlyByteBuf buffer) {
        short x = buffer.readShort();
        short y = buffer.readShort();
        short z = buffer.readShort();
        short vx = buffer.readShort();
        short vy = buffer.readShort();
        short vz = buffer.readShort();
        int flags = buffer.readUnsignedByte();
        if (flags > 1) {
            throw new DecoderException("Unknown black hole debris motion flags");
        }
        return new Motion(x, y, z, vx, vy, vz, flags == 1);
    }

    private static void writeMotion(FriendlyByteBuf buffer, Motion motion) {
        buffer.writeShort(motion.x());
        buffer.writeShort(motion.y());
        buffer.writeShort(motion.z());
        buffer.writeShort(motion.vx());
        buffer.writeShort(motion.vy());
        buffer.writeShort(motion.vz());
        buffer.writeBoolean(motion.frozen());
    }

    private static <T> T readReason(FriendlyByteBuf buffer, T[] reasons) {
        int index = buffer.readUnsignedByte();
        if (index >= reasons.length) {
            throw new DecoderException("Unknown black hole debris reason");
        }
        return reasons[index];
    }

    private static int readVarInt(FriendlyByteBuf buffer) {
        long value = readVarLong(buffer);
        if (value > Integer.MAX_VALUE) {
            throw new DecoderException("Black hole debris integer exceeds wire range");
        }
        return (int) value;
    }

    private static long readVarLong(FriendlyByteBuf buffer) {
        long value = 0;
        for (int shift = 0; shift < Long.SIZE - 1; shift += 7) {
            int next = buffer.readUnsignedByte();
            value |= (long) (next & 127) << shift;
            if ((next & 128) == 0) {
                if (shift != 0 && next == 0) {
                    throw new DecoderException("Non-canonical black hole debris integer");
                }
                return value;
            }
        }
        throw new DecoderException("Black hole debris integer exceeds wire range");
    }

    private static void checkDeltaCounts(int spawned, int corrected, int removed, int terrainHints) {
        if (spawned > MAX_SPAWN_ENTRIES || corrected > MAX_DELTA_ENTRIES || removed > MAX_DELTA_ENTRIES
                || spawned + corrected + removed > MAX_DELTA_ENTRIES || terrainHints < 0
                || terrainHints > MAX_SPAWN_ENTRIES) {
            throw new IllegalArgumentException("Too many black hole debris delta entries");
        }
    }

    private static void requireUniqueId(HashSet<Integer> ids, int id) {
        if (!ids.add(id)) {
            throw new IllegalArgumentException("Duplicate black hole debris ID");
        }
    }

    private static short fixed(double value, int scale) {
        long encoded = Math.round(value * scale);
        if (!Double.isFinite(value) || encoded < Short.MIN_VALUE || encoded > Short.MAX_VALUE) {
            throw new IllegalArgumentException("Black hole debris motion is outside wire range");
        }
        return (short) encoded;
    }

    private static boolean finite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    private static boolean nonnegativeFinite(float value) {
        return Float.isFinite(value) && value >= 0;
    }
}
