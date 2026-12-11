package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record ArmamentPayload(int userEntityId, boolean active, boolean permanent, int remainingTicks, long castStartGameTime)
        implements CustomPacketPayload {
    public static final long NO_CAST = -1L;
    public static final Type<ArmamentPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("armament"));
    public static final StreamCodec<FriendlyByteBuf, ArmamentPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ArmamentPayload::userEntityId,
            ByteBufCodecs.BOOL, ArmamentPayload::active,
            ByteBufCodecs.BOOL, ArmamentPayload::permanent,
            ByteBufCodecs.VAR_INT, ArmamentPayload::remainingTicks,
            ByteBufCodecs.VAR_LONG, ArmamentPayload::castStartGameTime,
            ArmamentPayload::new);

    @Override
    public Type<ArmamentPayload> type() {
        return TYPE;
    }
}