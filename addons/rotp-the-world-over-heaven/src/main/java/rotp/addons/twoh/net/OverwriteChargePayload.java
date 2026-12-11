package rotp.addons.twoh.net;

import rotp.addons.twoh.TheWorldOverHeavenAddon;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Compatibility view for clients that have not implemented the typed overwrite charge callback. */
public record OverwriteChargePayload(int mode, long cost, int requiredTicks, int heldTicks,
        boolean affordable, int[] targetIds, boolean end) implements CustomPacketPayload {
    public static final Type<OverwriteChargePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_charge"));
    public static final StreamCodec<FriendlyByteBuf, OverwriteChargePayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.mode);
                buf.writeVarLong(payload.cost);
                buf.writeVarInt(payload.requiredTicks);
                buf.writeVarInt(payload.heldTicks);
                buf.writeBoolean(payload.affordable);
                buf.writeVarIntArray(payload.targetIds);
                buf.writeBoolean(payload.end);
            },
            buf -> new OverwriteChargePayload(buf.readVarInt(), buf.readVarLong(),
                    buf.readVarInt(), buf.readVarInt(), buf.readBoolean(),
                    buf.readVarIntArray(OverwriteWire.MAX_ASSIGNMENTS), buf.readBoolean()));

    public OverwriteChargePayload {
        targetIds = targetIds.clone();
    }

    @Override
    public int[] targetIds() {
        return targetIds.clone();
    }

    @Override
    public Type<OverwriteChargePayload> type() {
        return TYPE;
    }
}
