package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record StandFullPowerPayload(int userEntityId, boolean fullPower) implements CustomPacketPayload {
    public static final Type<StandFullPowerPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("stand_full_power"));
    public static final StreamCodec<FriendlyByteBuf, StandFullPowerPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, StandFullPowerPayload::userEntityId,
            ByteBufCodecs.BOOL, StandFullPowerPayload::fullPower,
            StandFullPowerPayload::new);

    @Override
    public Type<StandFullPowerPayload> type() {
        return TYPE;
    }
}
