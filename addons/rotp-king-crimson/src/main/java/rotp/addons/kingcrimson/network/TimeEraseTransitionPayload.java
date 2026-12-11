package rotp.addons.kingcrimson.network;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.client.KingCrimsonTemporalClientState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TimeEraseTransitionPayload(boolean repeat)
        implements CustomPacketPayload {
    public static final TimeEraseTransitionPayload INSTANCE =
            new TimeEraseTransitionPayload(false);
    public static final TimeEraseTransitionPayload BLOOD_STEP =
            new TimeEraseTransitionPayload(true);
    public static final Type<TimeEraseTransitionPayload> TYPE =
            new Type<>(KingCrimsonAddon.id(
                    "time_erase_transition"));
    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            TimeEraseTransitionPayload> STREAM_CODEC =
                    StreamCodec.composite(ByteBufCodecs.BOOL,
                            TimeEraseTransitionPayload::repeat, TimeEraseTransitionPayload::new);

    public static void handle(
            TimeEraseTransitionPayload payload,
            IPayloadContext context) {
        Runnable animation = payload.repeat()
                ? KingCrimsonTemporalClientState::startBloodThrowStepTransition
                : KingCrimsonTemporalClientState::startTimeEraseTransition;
        context.enqueueWork(animation);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
