package rotp.core.client.entityrender.stand.aura;

import rotp.core.api.client.render.EntityMaskCompositeContext;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.core.JojoMod;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

final class StandAuraMaskCompositor {
    /** stand_aura_composite.fsh's WIDEST and OUTLINE_LEAD, in shape units; the smoke test holds them together. */
    static final float WIDEST = 0.5F;
    static final float OUTLINE_LEAD = 0.00158F;
    /** Its rays: farther than this they leave notches one sees, and take more reads than the outline's passes. */
    static final float RAYS_FARTHEST = 0.16F;
    static final float RAY_STEP = 0.16F / 48.0F;
    static final int RAYS = 16;
    /**
     * Of the mist's 260 or so reads a texel, what beginning its rays at the outline's distance saves: 118 to 208, reckoned
     * for two figures of 20 to 180 texels a block.
     */
    private static final int MIST_READS_SAVED = 150;

    private static EntityMaskPostEffect effect;

    private StandAuraMaskCompositor() {}

    static void register() {
        if (effect == null) {
            effect = EntityMaskPostEffect.register(
                    JojoMod.resLoc("stand_aura_fx/sdf"),
                    0,
                    StandAuraMaskCompositor::composite);
        }
    }

    static boolean queue(Entity entity, int color, float alpha, StandAuraRenderRequests.Decision decision) {
        // Under an Iris pack too: the effects are composited over the pack's final image (EntityMaskPostEffect.PackFinalTarget).
        StandAuraSettings settings = settings();
        boolean mist = decision.mist();
        ShaderInstance shader = mist
                ? StandAuraShaders.mist()
                : StandAuraShaders.composite();
        EntityMaskPostEffect current = effect;
        if (!settings.enabled
                || shader == null
                || current == null
                || !mist && !EntityMaskCompositeContext.canFindOutline()
                || alpha <= 0.0F) {
            return false;
        }
        current.setOutputScale(settings.framebufferScale);
        StandAuraDrawing drawing = mist
                ? StandAuraDrawing.of(settings, decision.ofScene())
                : StandAuraDrawing.of(settings, decision.ofScene(), entity);
        EntityMaskPostEffect.Reach reach = mist
                ? (auraThicknessScale, blockScale) -> StandAuraMist.reachBlocks(settings) * blockScale
                : (auraThicknessScale, blockScale) -> bandReach(drawing, auraThicknessScale, blockScale);
        return current.queue(
                entity,
                new AuraGroup(
                        entity.getId(),
                        color & 0xFFFFFF,
                        Float.floatToIntBits(
                                Mth.clamp(alpha, 0.0F, 1.0F)),
                        mist ? StandAuraFx.Style.MIST : StandAuraFx.Style.NORMAL,
                        drawing),
                reach);
    }

    private static void composite(
            EntityMaskCompositeContext context) {
        if (!(context.groupKey() instanceof AuraGroup group)) {
            return;
        }
        boolean mist = group.style() == StandAuraFx.Style.MIST;
        ShaderInstance shader = mist
                ? StandAuraShaders.mist()
                : StandAuraShaders.composite();
        if (shader == null) {
            return;
        }
        boolean roughOutline = mist && EntityMaskCompositeContext.canFindOutline()
                && context.roughOutlinePays(MIST_READS_SAVED);
        if (roughOutline) {
            context.findRoughOutline();
        }
        float raysReach = mist ? 0.0F : raysReach(context, group.drawing());
        float[] trail = trail(context, group.drawing());
        if (!mist && raysReach <= 0.0F) {
            context.findOutline(trail[0], trail[1]);
        }
        context.draw(
                shader,
                (activeShader, activeContext) -> {
                    if (mist) {
                        StandAuraShaders.applyMistUniforms(
                                activeShader,
                                activeContext,
                                group.color(),
                                group.alpha(),
                                roughOutline);
                    }
                    else {
                        StandAuraShaders.applyCompositeUniforms(
                                activeShader,
                                activeContext,
                                group.drawing(),
                                group.color(),
                                group.alpha(),
                                raysReach,
                                trail);
                    }
                });
    }

    static float[] trail(EntityMaskCompositeContext context, StandAuraDrawing drawing) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return drawing.motion().trail(
                context.partialTick(), camera.getLeftVector(), camera.getUpVector(), context.blockScale());
    }

    /**
     * How far the band's shader is to look for the outline by itself, in shape units, for a body too small to be worth the
     * passes of {@link EntityMaskCompositeContext#findOutline}; 0 for any other. Both give the same band but for small
     * notches at thin parts.
     */
    private static float raysReach(EntityMaskCompositeContext context, StandAuraDrawing drawing) {
        float reach = bandReach(drawing, context.auraThicknessScale(), context.blockScale());
        return reach > RAYS_FARTHEST || context.outlinePays(RAYS * Mth.ceil(reach / RAY_STEP)) ? 0.0F : reach;
    }

    /**
     * How far stand_aura_composite.fsh's band can go past the silhouette, in shape units: its auraWidth and edgeWarp with
     * every pattern at its peak, longer where it trails, never more than its widest, and what it takes off the distance
     * first. The shapes of the looks (uLook) only take away from it.
     */
    static float bandReach(StandAuraDrawing drawing, float auraThicknessScale, float blockScale) {
        StandAuraSettings settings = drawing.numbers();
        float chaos = settings.chaos;
        float width = Mth.lerp(chaos, settings.baseAuraWidth, settings.baseAuraWidth * 0.80F)
                + settings.auraWidthChaos * (Mth.lerp(chaos, 0.54F, 1.0F) + chaos * 0.36F)
                + Mth.lerp(chaos, 0.012F + 0.010F + 0.008F, 0.020F + 0.018F + 0.016F)
                + settings.edgeWarpStrength * chaos * (0.5F + 0.8F * 0.5F);
        float reach = width * auraThicknessScale * settings.auraThickness * drawing.motion().longest(blockScale);
        return Math.min(reach, WIDEST) + OUTLINE_LEAD;
    }

    private static StandAuraSettings settings() {
        return ClientModSettings.getSettingsReadOnly().standAura;
    }

    /** A group for each body: in a shared one the farther body got the nearer one's thickness, and one's clock ran both. */
    private record AuraGroup(int entityId, int color, int alphaBits, StandAuraFx.Style style, StandAuraDrawing drawing) {
        private float alpha() {
            return Float.intBitsToFloat(alphaBits);
        }
    }
}
