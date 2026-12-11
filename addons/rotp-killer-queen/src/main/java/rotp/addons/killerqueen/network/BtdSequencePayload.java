package rotp.addons.killerqueen.network;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The rewind sequence of the one who remembers (DESIGN 4.5 roles A, B, D), sent at the hold's start. */
public record BtdSequencePayload(int kind, int ticksToRewind, long fromDayTime, long toDayTime)
        implements CustomPacketPayload {
    public static final int ACTIVATION = 0;
    public static final int DETONATION_HOST = 1;
    public static final int DEATH_PICTURE = 2;

    public static final Type<BtdSequencePayload> TYPE = new Type<>(KillerQueenAddon.id("btd_sequence"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdSequencePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, BtdSequencePayload::kind,
                    ByteBufCodecs.VAR_INT, BtdSequencePayload::ticksToRewind,
                    ByteBufCodecs.VAR_LONG, BtdSequencePayload::fromDayTime,
                    ByteBufCodecs.VAR_LONG, BtdSequencePayload::toDayTime,
                    BtdSequencePayload::new);

    public static void handle(BtdSequencePayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().sequence(
                payload.kind(), payload.ticksToRewind(), payload.fromDayTime(), payload.toDayTime());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
