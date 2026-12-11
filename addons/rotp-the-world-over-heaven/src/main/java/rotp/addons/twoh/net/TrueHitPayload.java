package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record TrueHitPayload(double x, double y, double z, float scale) implements CustomPacketPayload {
    public static final Type<TrueHitPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("true_hit"));
    public static final StreamCodec<FriendlyByteBuf, TrueHitPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TrueHitPayload decode(FriendlyByteBuf buf) {
            return new TrueHitPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat());
        }

        @Override
        public void encode(FriendlyByteBuf buf, TrueHitPayload payload) {
            buf.writeDouble(payload.x());
            buf.writeDouble(payload.y());
            buf.writeDouble(payload.z());
            buf.writeFloat(payload.scale());
        }
    };

    @Override
    public Type<TrueHitPayload> type() {
        return TYPE;
    }
}