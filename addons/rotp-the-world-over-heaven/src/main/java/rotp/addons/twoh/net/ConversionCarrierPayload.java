package rotp.addons.twoh.net;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** Sent to the converted player when their item vessel enters or leaves a player's inventory. */
public record ConversionCarrierPayload(Optional<UUID> holder) implements CustomPacketPayload {
    public static final Type<ConversionCarrierPayload> TYPE =
            new Type<>(TheWorldOverHeavenAddon.id("conversion_carrier"));
    public static final StreamCodec<FriendlyByteBuf, ConversionCarrierPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), ConversionCarrierPayload::holder,
            ConversionCarrierPayload::new);

    @Override
    public Type<ConversionCarrierPayload> type() {
        return TYPE;
    }
}
