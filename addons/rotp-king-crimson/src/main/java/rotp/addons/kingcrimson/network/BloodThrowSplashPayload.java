package rotp.addons.kingcrimson.network;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.client.KingCrimsonBloodSplashOverlay;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Blood Throw landed on the player this is sent to, and to nobody else: the blood goes over his screen. */
public record BloodThrowSplashPayload(int durationTicks) implements CustomPacketPayload {
    /** Zero requests the original in-erase splash and its existing animation. */
    public static final BloodThrowSplashPayload INSTANCE = new BloodThrowSplashPayload(0);
    public static final Type<BloodThrowSplashPayload> TYPE = new Type<>(KingCrimsonAddon.id("blood_throw_splash"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BloodThrowSplashPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, BloodThrowSplashPayload::durationTicks,
                    BloodThrowSplashPayload::new);

    public static void handle(BloodThrowSplashPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> KingCrimsonBloodSplashOverlay.splash(payload.durationTicks()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
