package rotp.addons.twoh.net;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** Server-to-client cues for Heaven Summon, the arena, and the rift left in the origin dimension. */
public record RealmFxPayload(Phase stage, int casterId, long startGameTime, int leadInTicks, float pullRadius,
        List<Integer> targets, double arenaX, double arenaZ, float arenaRadius, float floorY, int nominalSeconds,
        List<Integer> rules, int homeFieldFlags, EndKind ending, int ticksBeforeMove,
        int standId, Vec3 from, Vec3 to, int targetId, int entityId, Vec3 at, float radius, long session, long openedAt,
        CopyFrame copy, boolean evolved)
        implements CustomPacketPayload {
    public enum Phase { CAST, CANCEL, SESSION, OVERTIME, END, BLINK, RETURN, RIFT, RIFT_END, COPY }

    public enum EndKind { EARLY, EXHAUSTED, ABRUPT }

    public enum CopyPhase { START, PROGRESS, COMPLETE, CANCEL }

    public record CopyFrame(UUID sessionId, ResourceLocation sourceDimension, BlockPos sourceCenter, BlockPos arenaCenter,
            int radius, int depth, int height, int processed, int total, CopyPhase phase, long edgeSeed,
            int openedTicks, int layer) {}

    // SESSION flags describe the effective buffs for the caster. The individual bits are clear when home field is off.
    public static final int HOME_FIELD = 1;
    public static final int SOUL_REGEN = 1 << 1;
    public static final int COOLDOWN = 1 << 2;
    public static final int INFINITE_STAMINA = 1 << 3;
    public static final int UNBOUND_RANGE = 1 << 4;
    public static final int INSTANT_STEP = 1 << 5;
    public static final int REMOTE_SPEED = 1 << 6;
    public static final int AURA_ARMOR = 1 << 7;
    public static final int SOUL_PRICE = 1 << 8;

    public static final Type<RealmFxPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("realm_fx"));
    public static final StreamCodec<FriendlyByteBuf, RealmFxPayload> STREAM_CODEC =
            StreamCodec.ofMember(RealmFxPayload::write, RealmFxPayload::read);

    public RealmFxPayload {
        targets = List.copyOf(targets);
        rules = List.copyOf(rules);
    }

    public RealmFxPayload(Phase stage, int casterId, long startGameTime, int leadInTicks, float pullRadius,
            List<Integer> targets, double arenaX, double arenaZ, float arenaRadius, float floorY, int nominalSeconds,
            List<Integer> rules, int homeFieldFlags, EndKind ending, int ticksBeforeMove, int standId, Vec3 from,
            Vec3 to, int targetId, int entityId, Vec3 at, float radius, long session, long openedAt) {
        this(stage, casterId, startGameTime, leadInTicks, pullRadius, targets, arenaX, arenaZ, arenaRadius, floorY,
                nominalSeconds, rules, homeFieldFlags, ending, ticksBeforeMove, standId, from, to, targetId, entityId,
                at, radius, session, openedAt, null);
    }

    public RealmFxPayload(Phase stage, int casterId, long startGameTime, int leadInTicks, float pullRadius,
            List<Integer> targets, double arenaX, double arenaZ, float arenaRadius, float floorY, int nominalSeconds,
            List<Integer> rules, int homeFieldFlags, EndKind ending, int ticksBeforeMove, int standId, Vec3 from,
            Vec3 to, int targetId, int entityId, Vec3 at, float radius, long session, long openedAt, CopyFrame copy) {
        this(stage, casterId, startGameTime, leadInTicks, pullRadius, targets, arenaX, arenaZ, arenaRadius, floorY,
                nominalSeconds, rules, homeFieldFlags, ending, ticksBeforeMove, standId, from, to, targetId, entityId,
                at, radius, session, openedAt, copy, true);
    }

    public static RealmFxPayload cast(int casterId, long startGameTime, int leadInTicks, float pullRadius,
            int[] targetIds) {
        return cast(casterId, startGameTime, leadInTicks, pullRadius, targetIds, true);
    }

    public static RealmFxPayload cast(int casterId, long startGameTime, int leadInTicks, float pullRadius,
            int[] targetIds, boolean evolved) {
        return new RealmFxPayload(Phase.CAST, casterId, startGameTime, leadInTicks, pullRadius,
                Arrays.stream(targetIds).boxed().toList(), 0, 0, 0, 0, 0, List.of(), 0, null, 0,
                0, Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, 0, 0, 0, null, evolved);
    }

    public static RealmFxPayload cancel(int casterId) {
        return new RealmFxPayload(Phase.CANCEL, casterId, 0, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0, null, 0,
                0, Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, 0, 0, 0);
    }

    public static RealmFxPayload session(double arenaX, double arenaZ, float arenaRadius, float floorY, int casterId,
            long startGameTime, int nominalSeconds) {
        return session(arenaX, arenaZ, arenaRadius, floorY, casterId, startGameTime, nominalSeconds, new int[0], 0);
    }

    public static RealmFxPayload session(double arenaX, double arenaZ, float arenaRadius, float floorY, int casterId,
            long startGameTime, int nominalSeconds, int[] ruleIndices, int homeFieldFlags) {
        return session(arenaX, arenaZ, arenaRadius, floorY, casterId, startGameTime, nominalSeconds, ruleIndices,
                homeFieldFlags, true);
    }

    public static RealmFxPayload session(double arenaX, double arenaZ, float arenaRadius, float floorY, int casterId,
            long startGameTime, int nominalSeconds, int[] ruleIndices, int homeFieldFlags, boolean evolved) {
        return new RealmFxPayload(Phase.SESSION, casterId, startGameTime, 0, 0, List.of(), arenaX, arenaZ, arenaRadius,
                floorY, nominalSeconds, Arrays.stream(ruleIndices).boxed().toList(), homeFieldFlags, null, 0,
                0, Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, 0, 0, 0, null, evolved);
    }

    public static RealmFxPayload overtime(long startGameTime) {
        return new RealmFxPayload(Phase.OVERTIME, 0, startGameTime, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0, null, 0,
                0, Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, 0, 0, 0);
    }

    public static RealmFxPayload end(EndKind kind, long startGameTime, int ticksBeforeMove) {
        return new RealmFxPayload(Phase.END, 0, startGameTime, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0, kind,
                ticksBeforeMove, 0, Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, 0, 0, 0);
    }

    public static RealmFxPayload blink(int standId, Vec3 from, Vec3 to, int targetId) {
        return new RealmFxPayload(Phase.BLINK, 0, 0, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0, null, 0,
                standId, from, to, targetId, 0, Vec3.ZERO, 0, 0, 0);
    }

    public static RealmFxPayload returned(int entityId, Vec3 at) {
        return new RealmFxPayload(Phase.RETURN, 0, 0, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0, null, 0,
                0, Vec3.ZERO, Vec3.ZERO, 0, entityId, at, 0, 0, 0);
    }

    public static RealmFxPayload rift(Vec3 at, float radius, long session, long openedAt) {
        return new RealmFxPayload(Phase.RIFT, 0, 0, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0, null, 0,
                0, Vec3.ZERO, Vec3.ZERO, 0, 0, at, radius, session, openedAt);
    }

    public static RealmFxPayload riftEnd(long session) {
        return new RealmFxPayload(Phase.RIFT_END, 0, 0, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0, null, 0,
                0, Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, 0, session, 0);
    }

    public static RealmFxPayload realityCopy(int casterId, CopyFrame frame) {
        return new RealmFxPayload(Phase.COPY, casterId, 0, 0, 0, List.of(), 0, 0, 0, 0, 0, List.of(), 0,
                null, 0, 0, Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, 0, 0, 0, frame);
    }

    public String phase() {
        return stage.name();
    }

    public String endKind() {
        return ending == null ? null : ending.name();
    }

    public int[] targetIds() {
        return targets.stream().mapToInt(Integer::intValue).toArray();
    }

    public int[] ruleIndices() {
        return rules.stream().mapToInt(Integer::intValue).toArray();
    }

    public double x() {
        return at.x;
    }

    public double y() {
        return at.y;
    }

    public double z() {
        return at.z;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeEnum(stage);
        switch (stage) {
        case CAST -> {
            buf.writeVarInt(casterId);
            buf.writeVarLong(startGameTime);
            buf.writeVarInt(leadInTicks);
            buf.writeFloat(pullRadius);
            buf.writeVarIntArray(targetIds());
            buf.writeBoolean(evolved);
        }
        case CANCEL -> buf.writeVarInt(casterId);
        case SESSION -> {
            buf.writeDouble(arenaX);
            buf.writeDouble(arenaZ);
            buf.writeFloat(arenaRadius);
            buf.writeFloat(floorY);
            buf.writeVarInt(casterId);
            buf.writeVarLong(startGameTime);
            buf.writeVarInt(nominalSeconds);
            buf.writeVarIntArray(ruleIndices());
            buf.writeVarInt(homeFieldFlags);
            buf.writeBoolean(evolved);
        }
        case OVERTIME -> buf.writeVarLong(startGameTime);
        case END -> {
            buf.writeEnum(ending);
            buf.writeVarLong(startGameTime);
            buf.writeVarInt(ticksBeforeMove);
        }
        case BLINK -> {
            buf.writeVarInt(standId);
            buf.writeVec3(from);
            buf.writeVec3(to);
            buf.writeVarInt(targetId);
        }
        case RETURN -> {
            buf.writeVarInt(entityId);
            buf.writeVec3(at);
        }
        case RIFT -> {
            buf.writeVec3(at);
            buf.writeFloat(radius);
            buf.writeVarLong(session);
            buf.writeVarLong(openedAt);
        }
        case RIFT_END -> buf.writeVarLong(session);
        case COPY -> {
            buf.writeVarInt(casterId);
            buf.writeUUID(copy.sessionId());
            buf.writeResourceLocation(copy.sourceDimension());
            buf.writeBlockPos(copy.sourceCenter());
            buf.writeBlockPos(copy.arenaCenter());
            buf.writeVarInt(copy.radius());
            buf.writeVarInt(copy.depth());
            buf.writeVarInt(copy.height());
            buf.writeVarInt(copy.processed());
            buf.writeVarInt(copy.total());
            buf.writeEnum(copy.phase());
            buf.writeLong(copy.edgeSeed());
            buf.writeVarInt(copy.openedTicks());
            buf.writeVarInt(copy.layer());
        }
        }
    }

    private static RealmFxPayload read(FriendlyByteBuf buf) {
        return switch (buf.readEnum(Phase.class)) {
        case CAST -> cast(buf.readVarInt(), buf.readVarLong(), buf.readVarInt(), buf.readFloat(), buf.readVarIntArray(),
                buf.readBoolean());
        case CANCEL -> cancel(buf.readVarInt());
        case SESSION -> session(buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                buf.readVarLong(), buf.readVarInt(), buf.readVarIntArray(), buf.readVarInt(), buf.readBoolean());
        case OVERTIME -> overtime(buf.readVarLong());
        case END -> end(buf.readEnum(EndKind.class), buf.readVarLong(), buf.readVarInt());
        case BLINK -> blink(buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readVarInt());
        case RETURN -> returned(buf.readVarInt(), buf.readVec3());
        case RIFT -> rift(buf.readVec3(), buf.readFloat(), buf.readVarLong(), buf.readVarLong());
        case RIFT_END -> riftEnd(buf.readVarLong());
        case COPY -> realityCopy(buf.readVarInt(), new CopyFrame(buf.readUUID(), buf.readResourceLocation(),
                buf.readBlockPos(), buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readEnum(CopyPhase.class), buf.readLong(),
                buf.readVarInt(), buf.readVarInt()));
        };
    }

    @Override
    public Type<RealmFxPayload> type() {
        return TYPE;
    }
}
