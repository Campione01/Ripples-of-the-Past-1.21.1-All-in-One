package rotp.addons.madeinheaven.client.cinematic;

import rotp.core.api.client.render.AddonPostEffect;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The cinematic's S1 (DESIGN B.1) as the core's final-target post effect: the light that engulfs everything living, and
 * its colours draining to grey, over the world after it is drawn (rotp_mih:shaders/post/universe_light.json, listed in
 * the workspace render matrix and Super Resolution's blacklist). Where the effect does not run, the cinematic's GUI veil
 * stands in for the light (CinematicOverlay).
 */
@OnlyIn(Dist.CLIENT)
public final class UniverseLightPostEffect {
    /** How much of the light the post effect lays over the world; the drain is whole at the veil's peak. */
    static final float LIGHT_SHARE = 0.55F;
    private static final AddonPostEffect EFFECT = AddonPostEffect.register(
            MadeInHeavenAddon.id("universe_light"),
            MadeInHeavenAddon.id("universe_light"),
            RenderLevelStageEvent.Stage.AFTER_LEVEL,
            (chain, frameTicks, compatibility) -> {
                float veil = UniverseCinematicClient.veil(
                        Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
                for (var pass : chain.passes) {
                    pass.getEffect().safeGetUniform("Drain").set(veil / CinematicTimeline.VEIL_PEAK);
                    pass.getEffect().safeGetUniform("Light").set(veil * LIGHT_SHARE);
                }
            });

    private UniverseLightPostEffect() {}

    /** Each client tick: on while the light stands, off otherwise, so the effect costs nothing outside S1. */
    static void sync(boolean light) {
        if (EFFECT.isActive() != light) {
            EFFECT.setActive(light);
        }
    }

    /** Whether the post effect draws the light this frame; the GUI veil stands in when it does not. */
    static boolean draws() {
        return EFFECT.isActive() && EFFECT.isLoaded();
    }
}
