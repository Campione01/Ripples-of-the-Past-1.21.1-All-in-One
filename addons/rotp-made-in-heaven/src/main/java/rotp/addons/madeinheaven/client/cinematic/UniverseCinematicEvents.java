package rotp.addons.madeinheaven.client.cinematic;

import rotp.core.client.cosmos.CosmosGuiFallback;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** The universe cinematic's client events. */
public final class UniverseCinematicEvents {
    private UniverseCinematicEvents() {}

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class Game {
        private Game() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            UniverseCinematicClient.tick();
        }

        @SubscribeEvent
        public static void onRenderFrame(RenderFrameEvent.Pre event) {
            UniverseCinematicClient.onRenderFrameStart();
        }

        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            UniverseCinematicClient.onRenderLevelStage(event);
        }

        // No outline of a block that is not drawn.
        @SubscribeEvent
        public static void onHighlightBlock(RenderHighlightEvent.Block event) {
            if (UniverseCinematicClient.hidesTerrain(event.getDeltaTracker().getGameTimeDeltaPartialTick(false))) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            UniverseCinematicClient.onLogout();
        }
    }

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        private Mod() {}

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(UniverseCinematicClient::registerCulling);
        }

        @SubscribeEvent
        public static void registerShaders(RegisterShadersEvent event) {
            BlackHoleSky.onRegisterShaders(event);
            BigBangSky.onRegisterShaders(event);
        }

        @SubscribeEvent
        public static void registerGuiLayers(RegisterGuiLayersEvent event) {
            // the last resort under a shader pack that the void shell could not reach: a dark sky over the world
            event.registerBelowAll(MadeInHeavenAddon.id("universe_void_fallback"), new CosmosGuiFallback(
                    UniverseCinematicClient::needsFallback,
                    ResourceLocation.withDefaultNamespace("textures/environment/end_sky.png"),
                    0xE0030108, 0.3F, 3.0F));
            event.registerAboveAll(MadeInHeavenAddon.id("universe_light"), CinematicOverlay.INSTANCE);
        }
    }
}
