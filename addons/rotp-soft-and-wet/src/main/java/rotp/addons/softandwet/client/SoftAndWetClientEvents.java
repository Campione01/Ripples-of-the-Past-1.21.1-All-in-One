package rotp.addons.softandwet.client;

import rotp.core.client.entityrender.stand.StandEntityRenderer;

import rotp.addons.softandwet.SoftAndWetAddon;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT)
public final class SoftAndWetClientEvents {
    private SoftAndWetClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                SoftAndWetAddon.SOFT_AND_WET_ENTITY.get(),
                StandEntityRenderer::new);
    }
}
