package rotp.addons.ger.client;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.evolution.GerEvolutionClient;
import rotp.addons.ger.client.evolution.GerEvolutionPreviewCommand;
import rotp.addons.ger.client.evolution.GerEvolutionScreenFx;
import rotp.addons.ger.client.evolution.EvolutionOpacity;
import rotp.addons.ger.client.evolution.EvolutionPicture;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(
        modid = GoldExperienceRequiemAddon.MOD_ID,
        value = Dist.CLIENT)
public final class GoldExperienceRequiemClientGameEvents {
    private GoldExperienceRequiemClientGameEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        GerDisablerPostEffect.syncFromLevel();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            GerRtzClientState.reset();
            GerInvasionClientState.reset();
            GerEvolutionClient.reset();
            return;
        }
        // A paused game ticks its client on: the server's clock stands, and the show and the evolution wait with it.
        if (!minecraft.isPaused()) {
            GerRtzClientState.tick();
            GerInvasionClientState.tick();
            GerAnswerClientState.tick();
            GerEvolutionClient.tick();
        }
        GerReturnToZeroPostEffect.tick();
        GerRtzGoldenPostEffect.tick();
    }

    // No outline of a block that is not drawn.
    @SubscribeEvent
    public static void onBlockHighlight(RenderHighlightEvent.Block event) {
        if (GerRtzClientState.hidesTerrain()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlaySoundSource(
            PlaySoundSourceEvent event) {
        if (event.getSound() instanceof GerReturnToZeroSound) {
            GerRtzDiagnostics.recordLoopSoundPlayback(
                    event.getSound());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void captureDisablerScreenTarget(
            RenderLevelStageEvent event) {
        GerDisablerPostEffect.captureScreenTarget(event);
    }

    // Before the core's post chains, which run at AFTER_LEVEL too and take the painted image.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void renderRtzVoidShell(
            RenderLevelStageEvent event) {
        GerRtzVoidShell.onRenderLevelStage(event);
        GerRtzGoldenPostEffect.captureView(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void renderLateRtzGeometry(
            RenderLevelStageEvent event) {
        GerRtzNormalRenderer.render(event);
        GerRtzGhostTrailRenderer.render(event);
        GerAnswerClientState.render(event);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            GerEvolutionClient.beforeEntities(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && !GerRtzPackAccess.inShadowPass()) {
            EvolutionPicture.renderPlain(event);
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && !GerRtzPackAccess.inShadowPass()) {
            EvolutionPicture.beforeTranslucents(event);
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            EvolutionPicture.render(event);
        }
    }

    @SubscribeEvent
    public static void beforeStandIsDrawn(
            RenderLivingEvent.Pre<?, ?> event) {
        EvolutionOpacity.beforeStand(event);
    }

    @SubscribeEvent
    public static void shakeEvolutionCamera(
            ViewportEvent.ComputeCameraAngles event) {
        GerEvolutionScreenFx.shakeCamera(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void computeRtzFogColor(
            ViewportEvent.ComputeFogColor event) {
        GerRtzGoldenFog.applyColor(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void renderRtzFog(
            ViewportEvent.RenderFog event) {
        GerRtzGoldenFog.applyDensity(event);
    }

    @SubscribeEvent
    public static void onLogout(
            ClientPlayerNetworkEvent.LoggingOut event) {
        GerRtzClientState.reset();
        GerInvasionClientState.reset();
        GerRtzVoidShell.close();
        GerDisablerClientState.clear();
        GerAnswerClientState.reset();
        GerEvolutionClient.reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            GerRtzClientState.reset();
            GerInvasionClientState.reset();
            GerEvolutionClient.reset();
        }
    }

    @SubscribeEvent
    public static void registerClientCommands(
            RegisterClientCommandsEvent event) {
        GerRtzVfxClientCommand.register(event);
        if (!Boolean.getBoolean("rotp.ger.previewCommands")) {
            return;
        }
        GerEvolutionPreviewCommand.register(event);
    }
}
