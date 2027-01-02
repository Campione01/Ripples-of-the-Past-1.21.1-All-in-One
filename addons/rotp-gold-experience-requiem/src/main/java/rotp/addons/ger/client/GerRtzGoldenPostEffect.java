package rotp.addons.ger.client;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import rotp.core.api.client.render.AddonPostEffect;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.postfx.SceneDepth;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import rotp.addons.ger.network.GerRtzPayloads.StartPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * What an ordinary Return to Zero does to the finished picture: at its beginning the band of light that runs out from its user
 * ({@link GerRtzGoldenBand}), and its gold for as long as it lasts where the game's own fog cannot carry it
 * ({@link GerRtzGoldenFog}), under a shader pack: there the pack's own sky and what is far away take the colour.
 */
@OnlyIn(Dist.CLIENT)
public final class GerRtzGoldenPostEffect {
    private static final AddonPostEffect EFFECT = AddonPostEffect.register(
            GoldExperienceRequiemAddon.id("rtz_golden"),
            GoldExperienceRequiemAddon.id("rtz_golden"),
            RenderLevelStageEvent.Stage.AFTER_LEVEL,
            GerRtzGoldenPostEffect::updateUniforms);
    /** Where no sky is: between midnight and noon. */
    private static final float DAY_WITHOUT_SKY = 0.5F;
    /** What {@link ClientLevel#getSkyDarken} gives at midnight; it is 1 at noon. */
    private static final float MIDNIGHT_SKY = 0.2F;

    private static final Matrix4f INVERSE_VIEW_PROJECTION = new Matrix4f();
    @Nullable private static StartPayload bandOf;
    /** Where the band began, in the world; null while its user is not to be found. */
    @Nullable private static Vec3 feet;
    private static Vec3 eye = Vec3.ZERO;

    private GerRtzGoldenPostEffect() {}

    public static void tick() {
        boolean golden = GerRtzClientState.activeMode() == Mode.NORMAL;
        if (!golden) {
            bandOf = null;
            feet = null;
        }
        EFFECT.setActive(golden
                && (ClientRenderCompatibility.snapshot().irisShaderPackInUse()
                        || GerRtzClientState.elapsedTicks() <= GerRtzGoldenBand.RUN_TICKS));
    }

    /** Before the core runs the post chains, at the same stage: they are not told how the world was drawn. */
    public static void captureView(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !EFFECT.isActive()) {
            return;
        }
        INVERSE_VIEW_PROJECTION.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
        eye = event.getCamera().getPosition();
        StartPayload active = GerRtzClientState.active();
        if (active != bandOf || feet == null) {
            bandOf = active;
            feet = active == null ? null : feetOfUser(active, event.getPartialTick().getGameTimeDeltaPartialTick(true));
        }
        SceneDepth.restoreMainDepth();
    }

    @Nullable
    private static Vec3 feetOfUser(StartPayload active, float partialTick) {
        ClientLevel level = Minecraft.getInstance().level;
        Entity user = level == null ? null : level.getPlayerByUUID(active.owner());
        return user == null ? null : user.getPosition(partialTick);
    }

    /** 0 at midnight, 1 at noon. */
    static float day(@Nullable ClientLevel level, float partialTick) {
        return level == null || !level.dimensionType().hasSkyLight() ? DAY_WITHOUT_SKY
                : (level.getSkyDarken(partialTick) - MIDNIGHT_SKY) / (1.0F - MIDNIGHT_SKY);
    }

    /** Where the band of the show that runs now began, in the world; null before its first frame is done. */
    @Nullable
    static Vec3 beganAt() {
        return bandOf != null && bandOf == GerRtzClientState.active() ? feet : null;
    }

    private static void updateUniforms(
            PostChain postChain, float frameDelta, ClientRenderCompatibility.Snapshot compatibility) {
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        boolean pack = compatibility.irisShaderPackInUse();
        float tone = pack ? GerRtzGoldenFog.intensity(partialTick) : 0.0F;
        if (tone > 0.0F) {
            GerRtzDiagnostics.recordFogApply();
        }
        StartPayload active = GerRtzClientState.active();
        float age = GerRtzClientState.elapsedTicks() + partialTick;
        float farBlocks = 1.0F / GerRtzGoldenFog.TARGET_DENSITY;
        float light = active == null || active != bandOf || feet == null ? 0.0F
                : GerRtzGoldenBand.light(age) * GerRtzGoldenFog.left(active, partialTick);
        Vec3 fromEye = feet == null ? Vec3.ZERO : feet.subtract(eye);
        var target = minecraft.getMainRenderTarget();
        int[] depthSize = GerRtzPackAccess.renderExtent(target.width, target.height);
        for (PostPass pass : postChain.passes) {
            // A program without the uniform gets a stand-in that takes the value and does nothing.
            EffectInstance program = pass.getEffect();
            program.safeGetUniform("InvViewProj").set(INVERSE_VIEW_PROJECTION);
            program.safeGetUniform("DepthSize").set((float) depthSize[0], (float) depthSize[1]);
            program.safeGetUniform("Gold").set(
                    GerRtzGoldenFog.TARGET_RED, GerRtzGoldenFog.TARGET_GREEN, GerRtzGoldenFog.TARGET_BLUE);
            program.safeGetUniform("FarBlocks").set(farBlocks);
            program.safeGetUniform("Tone").set(tone);
            program.safeGetUniform("Feet").set((float) fromEye.x, (float) fromEye.y, (float) fromEye.z);
            program.safeGetUniform("BandRadius").set(GerRtzGoldenBand.radiusBlocks(age));
            program.safeGetUniform("BandLight").set(light);
            program.safeGetUniform("BandAge").set(age);
            program.safeGetUniform("OwnBrightness").set(pack ? 1.0F : 0.0F);
            program.safeGetUniform("Day").set(day(minecraft.level, partialTick));
        }
    }
}
