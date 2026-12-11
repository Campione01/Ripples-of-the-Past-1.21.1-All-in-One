package rotp.addons.twoh.net;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

import static rotp.addons.twoh.net.OverwriteWireCodecs.TEXT;
import static rotp.addons.twoh.net.OverwriteWireCodecs.VECTOR;
import static rotp.addons.twoh.net.OverwriteWireCodecs.list;
import static rotp.addons.twoh.net.OverwriteWireCodecs.nullable;

public record BlackHoleFxPayload(String phase, int casterId, int standId, int holeId, long startGameTime,
        int chargeTicks, List<Swallow> swallowed, String endKind, @Nullable Vec3 aim, boolean clamped,
        float aimedDistance, String code, long number) implements CustomPacketPayload {
    public static final Type<BlackHoleFxPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("black_hole_fx"));
    public static final int MAX_SWALLOWED_POSITIONS = 8;
    /** The code of an END whose next second could not be paid; no other end names a cause. */
    public static final String UNPAID = "UNPAID";

    private static final StreamCodec<FriendlyByteBuf, Swallow> SWALLOW = StreamCodec.composite(
            VECTOR, Swallow::pos, TEXT, Swallow::kind, Swallow::new);
    private static final StreamCodec<FriendlyByteBuf, List<Swallow>> SWALLOWED = list(SWALLOW, MAX_SWALLOWED_POSITIONS);
    private static final StreamCodec<FriendlyByteBuf, Vec3> AIM = nullable(VECTOR);

    public static final StreamCodec<FriendlyByteBuf, BlackHoleFxPayload> STREAM_CODEC =
            StreamCodec.of(BlackHoleFxPayload::encode, BlackHoleFxPayload::decode);

    public BlackHoleFxPayload {
        swallowed = List.copyOf(swallowed);
    }

    public record Swallow(Vec3 pos, String kind) {}

    @Override
    public Type<BlackHoleFxPayload> type() {
        return TYPE;
    }

    private static void encode(FriendlyByteBuf buffer, BlackHoleFxPayload packet) {
        TEXT.encode(buffer, packet.phase());
        buffer.writeVarInt(packet.casterId());
        buffer.writeVarInt(packet.standId());
        buffer.writeVarInt(packet.holeId());
        buffer.writeVarLong(packet.startGameTime());
        buffer.writeVarInt(packet.chargeTicks());
        SWALLOWED.encode(buffer, packet.swallowed());
        TEXT.encode(buffer, packet.endKind());
        AIM.encode(buffer, packet.aim());
        buffer.writeBoolean(packet.clamped());
        buffer.writeFloat(packet.aimedDistance());
        TEXT.encode(buffer, packet.code());
        buffer.writeVarLong(packet.number());
    }

    private static BlackHoleFxPayload decode(FriendlyByteBuf buffer) {
        return new BlackHoleFxPayload(TEXT.decode(buffer), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readVarLong(), buffer.readVarInt(), SWALLOWED.decode(buffer), TEXT.decode(buffer), AIM.decode(buffer),
                buffer.readBoolean(), buffer.readFloat(), TEXT.decode(buffer), buffer.readVarLong());
    }
}
