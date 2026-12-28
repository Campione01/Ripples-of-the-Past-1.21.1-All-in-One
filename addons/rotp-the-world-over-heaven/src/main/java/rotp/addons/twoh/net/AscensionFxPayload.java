package rotp.addons.twoh.net;

import rotp.addons.twoh.TheWorldOverHeavenAddon;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record AscensionFxPayload(int userId, int standId, long startGameTime, int durationTicks, boolean rite)
        implements CustomPacketPayload {
    public static final Type<AscensionFxPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("ascension_fx"));
    public static final StreamCodec<FriendlyByteBuf, AscensionFxPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AscensionFxPayload::userId,
            ByteBufCodecs.VAR_INT, AscensionFxPayload::standId,
            ByteBufCodecs.VAR_LONG, AscensionFxPayload::startGameTime,
            ByteBufCodecs.VAR_INT, AscensionFxPayload::durationTicks,
            ByteBufCodecs.BOOL, AscensionFxPayload::rite,
            AscensionFxPayload::new);

    @Override
    public Type<AscensionFxPayload> type() {
        return TYPE;
    }
}
