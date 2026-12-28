package rotp.addons.twoh.net;

import java.util.UUID;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** Capture this exact incarnation now. Neither entity data nor a respawn delay travels over the wire. */
public record AnnihilationPayload(int entityId, UUID victimId, ResourceLocation dimension, Vec3 feet,
        int holdTicks, int killerId, byte kind) implements CustomPacketPayload {
    public static final byte KILL = 0, ERASE = 1, EXECUTION = 2;

    public static final Type<AnnihilationPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("annihilation"));
    public static final StreamCodec<FriendlyByteBuf, AnnihilationPayload> STREAM_CODEC = StreamCodec.of(
            (buf, fx) -> {
                buf.writeVarInt(fx.entityId());
                buf.writeUUID(fx.victimId());
                buf.writeResourceLocation(fx.dimension());
                OverwriteWireCodecs.VECTOR.encode(buf, fx.feet());
                buf.writeVarInt(fx.holdTicks());
                buf.writeVarInt(fx.killerId());
                buf.writeByte(fx.kind());
            },
            buf -> new AnnihilationPayload(buf.readVarInt(), buf.readUUID(), buf.readResourceLocation(),
                    OverwriteWireCodecs.VECTOR.decode(buf), buf.readVarInt(), buf.readVarInt(), readKind(buf)));

    private static byte readKind(FriendlyByteBuf buf) {
        byte kind = buf.readByte();
        if (kind < KILL || kind > EXECUTION) throw new DecoderException("Unknown annihilation kind " + kind);
        return kind;
    }

    public boolean execution() { return kind == EXECUTION; }

    @Override public Type<AnnihilationPayload> type() { return TYPE; }
}
