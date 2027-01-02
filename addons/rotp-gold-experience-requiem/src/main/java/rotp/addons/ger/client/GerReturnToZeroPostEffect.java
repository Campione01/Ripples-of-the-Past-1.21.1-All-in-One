package rotp.addons.ger.client;

import java.util.Set;

import org.joml.Vector3f;

import rotp.core.api.client.render.AddonPostEffect;
import rotp.core.api.client.render.ClientRenderCompatibility;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@OnlyIn(Dist.CLIENT)
public final class GerReturnToZeroPostEffect {
    private static final float SHADER_PACK_COSMIC_MAX_ALPHA = 0.72F;
    private static final ResourceLocation DONOR_CHAIN =
            GoldExperienceRequiemAddon.id("rtz_bad_signal");
    private static final ResourceLocation SHADER_PACK_CHAIN =
            GoldExperienceRequiemAddon.id(
                    "rtz_bad_signal_shader_pack");
    private static final AddonPostEffect EFFECT =
            AddonPostEffect.registerRoutes(
                    GoldExperienceRequiemAddon.id(
                            "rtz_bad_signal"),
                    Set.of(DONOR_CHAIN, SHADER_PACK_CHAIN),
                    DONOR_CHAIN,
                    RenderLevelStageEvent.Stage.AFTER_LEVEL,
                    GerReturnToZeroPostEffect::updateUniforms);

    private GerReturnToZeroPostEffect() {}

    public static void tick() {
        boolean active = GerRtzClientState.activeMode()
                == Mode.TIME_ERASE;
        boolean oldMix = active && GerRtzVoidShell.needsOldMix();
        // The cosmos stands behind the world now, so the chain is only the bad signal; the mix over the image is what is left to a pack
        // the shell cannot serve.
        if (active) {
            EFFECT.setPostChainLocation(
                    oldMix
                            ? SHADER_PACK_CHAIN
                            : DONOR_CHAIN);
        }
        // The cosmos of an invasion is the background alone: no bad signal over the world he plays in.
        EFFECT.setActive(active
                && (!GerRtzClientState.sustainedActive() || oldMix));
    }

    public static void reset() {
        EFFECT.setActive(false);
    }

    private static void updateUniforms(
            PostChain postChain,
            float frameDelta,
            ClientRenderCompatibility.Snapshot compatibility) {
        GerRtzDiagnostics.recordPostProcess();
        // frameDelta is how long the frame took; the clock needs how far into the tick it stands.
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        float elapsed =
                GerRtzClientState.elapsedTicks() + partialTick;
        float envelope = GerRtzClientState.lifecycleAlpha(
                partialTick);
        float pulse = 0.94F
                + 0.06F * Mth.sin(elapsed * 0.25F);
        float intensity = Mth.clamp(
                (0.26F + 0.6F * (float) Mth.smoothstep(envelope)) * pulse,
                0.0F,
                1.0F);
        var camera = minecraft
                .gameRenderer.getMainCamera();
        Vector3f look = new Vector3f(
                camera.getLookVector()).normalize();
        Vector3f up = new Vector3f(
                camera.getUpVector()).normalize();
        Vector3f right = new Vector3f(look)
                .cross(up)
                .normalize();
        for (PostPass pass : postChain.passes) {
            // A program without the uniform gets a stand-in that takes the value and does nothing.
            EffectInstance program = pass.getEffect();
            program.safeGetUniform("ElapsedTicks").set(elapsed);
            program.safeGetUniform("Intensity").set(intensity);
            program.safeGetUniform("Alpha").set(
                    compatibility.irisShaderPackInUse()
                            ? Math.min(
                                    envelope,
                                    SHADER_PACK_COSMIC_MAX_ALPHA)
                            : envelope);
            setVector(program, "CameraLook", look);
            setVector(program, "CameraUp", up);
            setVector(program, "CameraRight", right);
        }
    }

    private static void setVector(
            EffectInstance program,
            String uniformName,
            Vector3f value) {
        program.safeGetUniform(uniformName)
                .set(value.x(), value.y(), value.z());
    }

}
