package rotp.addons.killerqueen.network;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The tiny Killer Queen's leap from the host's eye to the trigger player's (DESIGN 4.3), in the user's Killer Queen
 * skin ({@code skinId} as the guard's DATA_SKIN: "" for the default).
 */
public record BtdTriggerCuePayload(int hostId, int triggerId, int flightTicks, String skinId)
        implements CustomPacketPayload {
    public static final Type<BtdTriggerCuePayload> TYPE = new Type<>(KillerQueenAddon.id("btd_trigger_cue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdTriggerCuePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, BtdTriggerCuePayload::hostId,
                    ByteBufCodecs.VAR_INT, BtdTriggerCuePayload::triggerId,
                    ByteBufCodecs.VAR_INT, BtdTriggerCuePayload::flightTicks,
                    ByteBufCodecs.STRING_UTF8, BtdTriggerCuePayload::skinId,
                    BtdTriggerCuePayload::new);

    public static void handle(BtdTriggerCuePayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().triggerCue(payload.hostId(), payload.triggerId(), payload.flightTicks(),
                payload.skinId());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
