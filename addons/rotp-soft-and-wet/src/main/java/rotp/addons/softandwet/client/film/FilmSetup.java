package rotp.addons.softandwet.client.film;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.core.client.cosmos.CosmosCompositeHooks;

/**
 * Registers the film's depth copy with the core's hook that runs before a shader pack's composites, and the ladder
 * step's pixel picture for when the films cannot be drawn.
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FilmSetup {
    private FilmSetup() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        CosmosCompositeHooks.register(SoftAndWetAddon.id("film_depth"), FilmPass::beforeComposites);
    }

    @SubscribeEvent
    public static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(SoftAndWetAddon.BUBBLE_SCAFFOLD_DATA.get(),
                context -> new LadderFallbackRenderer());
    }
}
