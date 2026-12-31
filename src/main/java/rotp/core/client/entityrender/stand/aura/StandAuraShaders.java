package rotp.core.client.entityrender.stand.aura;

import rotp.core.api.client.render.EntityMaskCompositeContext;
import rotp.core.client.shader.ModShaders;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * ShaderInstance adaptation of StandAuraFx's GPL-3.0 billboard compositor.
 */
public final class StandAuraShaders {
    private static final float[] SILVER = {0.95F, 0.97F, 1.0F};
    private static final float[] PALE_BLUE = {0.74F, 0.82F, 0.97F};
    private static ShaderInstance composite;
    private static ShaderInstance mist;

    private StandAuraShaders() {}

    public static void loadCoreShader(RegisterShadersEvent event) {
        composite = null;
        mist = null;
        ModShaders.loadPrivateTargetCoreShader(
                event,
                JojoMod.resLoc("stand_aura_composite"),
                DefaultVertexFormat.POSITION_TEX,
                shader -> composite = shader);
        ModShaders.loadPrivateTargetCoreShader(
                event,
                JojoMod.resLoc("stand_aura_mist"),
                DefaultVertexFormat.POSITION_TEX,
                shader -> mist = shader);
    }

    static ShaderInstance composite() {
        return composite;
    }

    static ShaderInstance mist() {
        return mist;
    }

    /**
     * The mist style: its width and noise in world blocks through the group's unclamped block scale.
     *
     * @param roughOutline whether the group has {@link EntityMaskCompositeContext#findRoughOutline}; the picture is the same
     */
    static void applyMistUniforms(
            ShaderInstance shader,
            EntityMaskCompositeContext context,
            int color,
            float alpha,
            boolean roughOutline) {
        shader.safeGetUniform("uRoughOutline").set(roughOutline ? 1.0F : 0.0F);
        StandAuraSettings settings =
                ClientModSettings.getSettingsReadOnly().standAura;
        float blockScale = context.blockScale();
        shader.safeGetUniform("uColor").set(
                (color >> 16 & 0xFF) / 255.0F,
                (color >> 8 & 0xFF) / 255.0F,
                (color & 0xFF) / 255.0F);
        shader.safeGetUniform("uAlpha").set(
                StandAuraMist.ALPHA * settings.globalAlpha * alpha);
        shader.safeGetUniform("uWidth").set(
                StandAuraMist.widthBlocks(settings) * blockScale);
        shader.safeGetUniform("uInner").set(StandAuraMist.INNER);
        shader.safeGetUniform("uPlume").set(StandAuraMist.PLUME);
        shader.safeGetUniform("uBlockScale").set(blockScale);
        shader.safeGetUniform("uAnchor").set(
                context.anchorX(), context.anchorY());
        shader.safeGetUniform("uTime").set(StandAuraMist.noiseTime(
                context.primaryEntity().tickCount, context.partialTick()));
        shader.safeGetUniform("uFreq").set(StandAuraMist.FREQUENCY);
        shader.safeGetUniform("uRise").set(StandAuraMist.RISE);
        shader.safeGetUniform("uWhiten").set(StandAuraMist.WHITEN);
        shader.safeGetUniform("uDepthWriteFloor").set(
                StandAuraMist.DEPTH_WRITE_FLOOR);
    }

    static void applyCompositeUniforms(
            ShaderInstance shader,
            EntityMaskCompositeContext context,
            StandAuraDrawing drawing,
            int color,
            float alpha,
            float raysReach) {
        StandAuraSettings settings = drawing.numbers();
        shader.safeGetUniform("uRaysReach").set(raysReach);
        shader.safeGetUniform("uLook").set(
                drawing.shape().waves(),
                drawing.shape().glow(),
                drawing.shape().haze());
        shader.safeGetUniform("uAnchor").set(
                context.anchorX(), context.anchorY());
        shader.safeGetUniform("uBlockScale").set(context.blockScale());
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        float[] trail = drawing.motion().trail(context.partialTick(),
                camera.getLeftVector(), camera.getUpVector(), context.blockScale());
        shader.safeGetUniform("uTrail").set(trail[0], trail[1]);
        float edgeGain = drawing.motion().edge(context.partialTick());
        float thickness = context.auraThicknessScale()
                * settings.auraThickness;
        float[] base = liftedBaseColor(color);
        float[] innerA = mix(base, PALE_BLUE, 0.16F);
        float[] innerB = mix(base, SILVER, 0.28F);
        float[] outerA = mix(base, PALE_BLUE, 0.34F);
        float[] outerB = mix(base, SILVER, 0.48F);
        float[] edge = mix(base, SILVER, 0.62F);

        shader.safeGetUniform("uTime").set(drawing.seconds(
                context.primaryEntity().tickCount, context.partialTick()));
        shader.safeGetUniform("uChaos").set(settings.chaos);
        shader.safeGetUniform("uGlobalAlpha").set(
                settings.globalAlpha * alpha);
        shader.safeGetUniform("uShapeScale").set(
                settings.shapeScaleX,
                settings.shapeScaleY);
        shader.safeGetUniform("uShapeOffset").set(
                settings.shapeOffsetX,
                settings.shapeOffsetY);
        shader.safeGetUniform("uAuraThickness").set(thickness);
        shader.safeGetUniform("uBaseAuraWidth").set(
                settings.baseAuraWidth * thickness);
        shader.safeGetUniform("uAuraWidthChaos").set(
                settings.auraWidthChaos * thickness);
        shader.safeGetUniform("uEdgeWarpStrength").set(
                settings.edgeWarpStrength * thickness);
        shader.safeGetUniform("uNoiseScale").set(settings.noiseScale);
        shader.safeGetUniform("uFillAlphaBase")
                .set(settings.fillAlphaBase);
        shader.safeGetUniform("uFillAlphaFlow")
                .set(settings.fillAlphaFlow);
        shader.safeGetUniform("uCoreAlpha").set(settings.coreAlpha);
        shader.safeGetUniform("uEdgeAlphaBase")
                .set(settings.edgeAlphaBase * edgeGain);
        shader.safeGetUniform("uEdgeAlphaFlow")
                .set(settings.edgeAlphaFlow * edgeGain);
        shader.safeGetUniform("uRimAlpha").set(settings.rimAlpha);
        setVec3(shader, "uInnerColorA", innerA);
        setVec3(shader, "uInnerColorB", innerB);
        setVec3(shader, "uOuterColorA", outerA);
        setVec3(shader, "uOuterColorB", outerB);
        setVec3(shader, "uEdgeColor", edge);
        setVec3(shader, "uRimColor", SILVER);
        shader.safeGetUniform("uInnerHighlightBase")
                .set(settings.innerHighlightBase);
        shader.safeGetUniform("uInnerHighlightFlow")
                .set(settings.innerHighlightFlow);
        shader.safeGetUniform("uOuterHighlightBase")
                .set(settings.outerHighlightBase);
        shader.safeGetUniform("uOuterHighlightFlow")
                .set(settings.outerHighlightFlow);
        shader.safeGetUniform("uEdgeHighlightStrength")
                .set(settings.edgeHighlightStrength);
    }

    private static void setVec3(
            ShaderInstance shader, String uniform, float[] value) {
        shader.safeGetUniform(uniform)
                .set(value[0], value[1], value[2]);
    }

    private static float[] liftedBaseColor(int color) {
        float red = (color >> 16 & 0xFF) / 255.0F;
        float green = (color >> 8 & 0xFF) / 255.0F;
        float blue = (color & 0xFF) / 255.0F;
        float luminance =
                0.299F * red + 0.587F * green + 0.114F * blue;
        float lift = luminance < 0.35F
                ? (0.35F - luminance) * 1.15F
                : 0.0F;
        return new float[] {
                clamp(red + (1.0F - red) * lift),
                clamp(green + (1.0F - green) * lift),
                clamp(blue + (1.0F - blue) * lift)
        };
    }

    private static float[] mix(
            float[] first, float[] second, float amount) {
        return new float[] {
                clamp(first[0] + (second[0] - first[0]) * amount),
                clamp(first[1] + (second[1] - first[1]) * amount),
                clamp(first[2] + (second[2] - first[2]) * amount)
        };
    }

    private static float clamp(float value) {
        return Math.max(0.0F, Math.min(value, 1.0F));
    }
}
