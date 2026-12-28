package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record MayAbsorbPayload(boolean available) implements CustomPacketPayload {
    public static final Type<MayAbsorbPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("may_absorb"));
    public static final StreamCodec<FriendlyByteBuf, MayAbsorbPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, MayAbsorbPayload::available, MayAbsorbPayload::new);

    @Override
    public Type<MayAbsorbPayload> type() {
        return TYPE;
    }
}
