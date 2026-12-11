package rotp.addons.killerqueen.network;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The golden cracks over a body before it bursts (owner G7): they spread over {@code ticks} from now; 0 takes them off.
 * The client draws them; the server only says when they start and stop.
 */
public record BtdCrackPayload(int entityId, int ticks) implements CustomPacketPayload {
    public static final Type<BtdCrackPayload> TYPE = new Type<>(KillerQueenAddon.id("btd_cracks"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdCrackPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, BtdCrackPayload::entityId,
                    ByteBufCodecs.VAR_INT, BtdCrackPayload::ticks,
                    BtdCrackPayload::new);

    public static void handle(BtdCrackPayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().cracks(payload.entityId(), payload.ticks());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
