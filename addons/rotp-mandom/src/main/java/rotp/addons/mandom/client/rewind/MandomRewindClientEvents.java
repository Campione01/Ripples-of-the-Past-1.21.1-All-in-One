package rotp.addons.mandom.client.rewind;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.presentation.RetraceCancelRule;
import rotp.core.client.ui.hud_layout.HudLayout;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Wiring of the rewind presentation into the client. */
public final class MandomRewindClientEvents {
    private MandomRewindClientEvents() {}

    @EventBusSubscriber(modid = MandomAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void registerGuiLayers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.CROSSHAIR, MandomRewindWatchLayer.ID, new MandomRewindWatchLayer());
            HudLayout.register(MandomRewindWatchLayer.spec());
        }

        @SubscribeEvent
        public static void registerShaders(RegisterShadersEvent event) {
            MandomRewindPulse.registerShader(event);
        }

        @SubscribeEvent
        public static void bakeModels(EntityRenderersEvent.AddLayers event) {
            MandomRewindAfterimages.bake(event.getEntityModels());
        }
    }

    @EventBusSubscriber(modid = MandomAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameBus {
        private static final PoseStack IDENTITY = new PoseStack();

        private GameBus() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            MandomRewindClient.tick(Minecraft.getInstance());
        }

        @SubscribeEvent
        public static void onFrame(RenderFrameEvent.Pre event) {
            MandomRewindClient.frame(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }

        @SubscribeEvent
        public static void onRenderStage(RenderLevelStageEvent event) {
            var stage = event.getStage();
            if ((stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES && stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES)
                    || !MandomRewindEchoes.any()) {
                return;
            }
            Minecraft minecraft = Minecraft.getInstance();
            var source = minecraft.renderBuffers().bufferSource();
            // The translucent silhouettes need the entities behind them in the color buffer first.
            var drawStage = WorldRenderBuffers.batchesWorld(source) ? RenderLevelStageEvent.Stage.AFTER_PARTICLES
                    : RenderLevelStageEvent.Stage.AFTER_ENTITIES;
            if (stage != drawStage || ClientRenderCompatibility.isIrisShadowPass()) return;
            MandomRewindEchoes.render(
                    minecraft,
                    event.getCamera(),
                    event.getPoseStack() == null ? IDENTITY : event.getPoseStack(),
                    MandomRewindClient.time(event.getPartialTick().getGameTimeDeltaPartialTick(false)),
                    WorldRenderBuffers.ordered(source));
        }

        /** While the view retraces in first person, the hands stay out of it. */
        @SubscribeEvent
        public static void onRenderHand(RenderHandEvent event) {
            Minecraft minecraft = Minecraft.getInstance();
            if (MandomRetraceCamera.active() && minecraft.getCameraEntity() == minecraft.player) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onKey(InputEvent.Key event) {
            if (!MandomRetraceCamera.active()) {
                return;
            }
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.options.keyScreenshot.matches(event.getKey(), event.getScanCode())
                    || minecraft.options.keyFullscreen.matches(event.getKey(), event.getScanCode())) {
                return;
            }
            MandomRetraceCamera.input(
                    RetraceCancelRule.key(event.getKey(), event.getAction()), MandomRewindClient.now());
        }

        @SubscribeEvent
        public static void onMouseButton(InputEvent.MouseButton.Pre event) {
            if (MandomRetraceCamera.active()) {
                MandomRetraceCamera.input(RetraceCancelRule.button(event.getAction()), MandomRewindClient.now());
            }
        }

        @SubscribeEvent
        public static void onScroll(InputEvent.MouseScrollingEvent event) {
            if (MandomRetraceCamera.active()) {
                MandomRetraceCamera.input(RetraceCancelRule.PRESS, MandomRewindClient.now());
            }
        }

        @SubscribeEvent
        public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            MandomRewindClient.reset();
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                MandomRewindClient.reset();
            }
        }
    }
}
