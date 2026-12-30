package rotp.core.client.entityrender.stand.aura;

import rotp.core.api.client.render.EntityMaskCompositeContext;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.core.JojoMod;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

final class StandAuraMaskCompositor {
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

    static boolean queue(Entity entity, int color, float alpha, StandAuraFx.Style style) {
        // Under an Iris pack too: the effects are composited over the pack's final image (EntityMaskPostEffect.PackFinalTarget).
        StandAuraSettings settings = settings();
        boolean mist = style == StandAuraFx.Style.MIST;
        ShaderInstance shader = mist
                ? StandAuraShaders.mist()
                : StandAuraShaders.composite();
        EntityMaskPostEffect current = effect;
        if (!settings.enabled
                || shader == null
                || current == null
                || alpha <= 0.0F) {
            return false;
        }
        current.setOutputScale(settings.framebufferScale);
        return current.queue(
                entity,
                new AuraGroup(
                        entity.getId(),
                        color & 0xFFFFFF,
                        Float.floatToIntBits(
                                Mth.clamp(alpha, 0.0F, 1.0F)),
                        mist ? StandAuraFx.Style.MIST : StandAuraFx.Style.NORMAL),
                mist ? mistPadding(entity, settings) : shapePadding(settings));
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
        context.draw(
                shader,
                (activeShader, activeContext) -> {
                    if (mist) {
                        StandAuraShaders.applyMistUniforms(
                                activeShader,
                                activeContext,
                                group.color(),
                                group.alpha());
                    }
                    else {
                        StandAuraShaders.applyCompositeUniforms(
                                activeShader,
                                activeContext,
                                group.color(),
                                group.alpha());
                    }
                });
    }

    /** The mist reaches further than the band: its padding follows its reach in blocks at the entity's distance. */
    private static float mistPadding(
            Entity entity, StandAuraSettings settings) {
        Vec3 camera = Minecraft.getInstance().gameRenderer
                .getMainCamera().getPosition();
        float distance = (float) Math.sqrt(entity.getBoundingBox()
                .getCenter().distanceToSqr(camera));
        return StandAuraMist.shapePadding(
                distance,
                RenderSystem.getProjectionMatrix().m11(),
                settings);
    }

    private static float shapePadding(
            StandAuraSettings settings) {
        float width = (settings.baseAuraWidth
                + settings.auraWidthChaos * 1.9F
                + settings.edgeWarpStrength * 2.0F
                + 0.07F) * settings.auraThickness;
        return Mth.clamp(
                Math.max(width * 2.6F, 0.18F),
                0.08F,
                0.75F);
    }

    private static StandAuraSettings settings() {
        return ClientModSettings.getSettingsReadOnly().standAura;
    }

    /** A group for each body: in a shared one the farther body got the nearer one's thickness, and one's clock ran both. */
    private record AuraGroup(int entityId, int color, int alphaBits, StandAuraFx.Style style) {
        private float alpha() {
            return Float.intBitsToFloat(alphaBits);
        }
    }
}
