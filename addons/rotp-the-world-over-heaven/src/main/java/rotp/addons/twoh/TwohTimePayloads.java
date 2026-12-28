package rotp.addons.twoh;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.twoh.net.TimeFlowAimPayloads;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TwohTimePayloads {
    private TwohTimePayloads() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        TwohProjectileRelease.register(registrar.versioned("2").optional());
        TwohPositionEcho.register(registrar);
        var aim = registrar.versioned("2").optional();
        aim.playToServer(TimeFlowAimPayloads.Request.TYPE, TimeFlowAimPayloads.Request.STREAM_CODEC,
                (request, context) -> TwohTimeFlowAim.receive(context.player(), request));
        aim.versioned("3").playToClient(TimeFlowAimPayloads.Reply.TYPE, TimeFlowAimPayloads.Reply.STREAM_CODEC,
                (reply, context) -> TimeFlowAimPayloads.accept(reply));
    }
}
