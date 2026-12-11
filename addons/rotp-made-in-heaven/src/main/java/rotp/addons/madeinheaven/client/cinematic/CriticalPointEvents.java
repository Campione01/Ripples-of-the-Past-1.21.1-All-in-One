package rotp.addons.madeinheaven.client.cinematic;

import rotp.core.client.cosmos.CosmosGuiFallback;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.client.sky.ClimbRing;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDrownEvent;

/** The critical crossing's and the climb ring's client events. */
public final class CriticalPointEvents {
    private CriticalPointEvents() {}

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class Game {
        private Game() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            CriticalPointClient.tick();
        }

        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            CriticalPointClient.onRenderLevelStage(event);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onScreenRender(ScreenEvent.Render.Post event) {
            if (CriticalPointClient.coversLoadingScreen(event.getScreen())) {
                GuiGraphics graphics = event.getGuiGraphics();
                graphics.fill(RenderType.guiOverlay(), 0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xFFFFFFFF);
                graphics.flush();
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            CriticalPointClient.onLogout();
            ClimbRing.release();
        }

        // No outline of a block that is not drawn.
        @SubscribeEvent
        public static void onHighlightBlock(RenderHighlightEvent.Block event) {
            if (CriticalPointClient.hidesWorld()) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onFogColor(ViewportEvent.ComputeFogColor event) {
            float[] fog = CriticalPointClient.fogColor();
            if (fog != null) {
                event.setRed(fog[0]);
                event.setGreen(fog[1]);
                event.setBlue(fog[2]);
            }
        }

        // After the server's rule on the same bus in a single-player game, which only takes its own players.
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void onBreathe(LivingBreatheEvent event) {
            CriticalPointClient.onBreathe(event);
        }

        @SubscribeEvent
        public static void onDrown(LivingDrownEvent event) {
            if (CriticalPointClient.holdsLocalAir(event.getEntity())) {
                event.setCanceled(true);
            }
        }
    }

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        private Mod() {}

        @SubscribeEvent
        public static void registerShaders(RegisterShadersEvent event) {
            CriticalCosmosSky.onRegisterShaders(event);
            CriticalPointOverlay.onRegisterShaders(event);
            ClimbRing.onRegisterShaders(event);
        }

        // Over the world, the hand and the vignette; under the HUD, so the air stays readable in the white.
        @SubscribeEvent
        public static void registerGuiLayers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, MadeInHeavenAddon.id("critical_light"),
                    CriticalPointOverlay.INSTANCE);
            // the last resort under a shader pack that the void shell could not reach: a dark sky over the world
            event.registerBelowAll(MadeInHeavenAddon.id("critical_void_fallback"), new CosmosGuiFallback(
                    CriticalPointClient::needsFallback,
                    ResourceLocation.withDefaultNamespace("textures/environment/end_sky.png"),
                    0xE0030108, 0.3F, 3.0F));
        }
    }
}
