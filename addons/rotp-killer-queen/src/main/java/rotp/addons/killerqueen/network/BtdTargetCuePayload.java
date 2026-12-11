package rotp.addons.killerqueen.network;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** This client's player will be hit in {@code ticks} (the 40-tick delay: eye vignette, countdown). */
public record BtdTargetCuePayload(int ticks) implements CustomPacketPayload {
    public static final Type<BtdTargetCuePayload> TYPE = new Type<>(KillerQueenAddon.id("btd_target_cue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdTargetCuePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, BtdTargetCuePayload::ticks, BtdTargetCuePayload::new);

    public static void handle(BtdTargetCuePayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().targetCue(payload.ticks());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
