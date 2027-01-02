package rotp.addons.oasis.network;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.client.BurstEars;
import rotp.addons.oasis.ground.Heard;
import rotp.addons.oasis.ground.OwnGround;

@EventBusSubscriber(modid = OasisAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class OasisNetwork {
    private static final String VERSION = "1";

    private OasisNetwork() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        registrar.playToClient(SunkenPayload.TYPE, SunkenPayload.CODEC,
                (payload, context) -> OwnGround.onSunken(context.player(), payload));
        registrar.playToClient(HardLandPayload.TYPE, HardLandPayload.CODEC,
                (payload, context) -> OwnGround.onHardLand(context.player(), payload));
        registrar.playToClient(HeardPayload.TYPE, HeardPayload.CODEC, (payload, context) -> Heard.on(context.player(), payload));
        registrar.playToClient(HeldToPayload.TYPE, HeldToPayload.CODEC,
                (payload, context) -> OwnGround.onHeldTo(context.player(), payload));
        registrar.playToClient(EarsBurstPayload.TYPE, EarsBurstPayload.CODEC,
                (payload, context) -> BurstEars.on(context.player(), payload));
    }
}
