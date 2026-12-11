package rotp.addons.twoh.net;

import rotp.addons.twoh.TheWorldOverHeavenAddon;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SoulEnergyPayload(long value, long delta, long drainPerSecond, int ticksToDoubling)
        implements CustomPacketPayload {
    public static final Type<SoulEnergyPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("soul_energy"));
    public static final StreamCodec<FriendlyByteBuf, SoulEnergyPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, SoulEnergyPayload::value,
            ByteBufCodecs.VAR_LONG, SoulEnergyPayload::delta,
            ByteBufCodecs.VAR_LONG, SoulEnergyPayload::drainPerSecond,
            ByteBufCodecs.VAR_INT, SoulEnergyPayload::ticksToDoubling,
            SoulEnergyPayload::new);

    @Override
    public Type<SoulEnergyPayload> type() {
        return TYPE;
    }
}
