package rotp.core.client.entityrender.stand.aura;

import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerProvider;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.powersystem.standpower.entity.StandEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

final class LivingAuraLayer
        implements LivingEntityRenderLayerProvider {
    @Override
    public void render(LivingEntityRenderLayerContext context) {
        StandAuraSettings settings =
                ClientModSettings.getSettingsReadOnly().standAura;
        LivingEntity entity = context.entity();
        if (!settings.visible()
                || EntityMaskPostEffect.isCapturePass()
                || entity instanceof StandEntity
                || isInvisibleToLocalPlayer(entity)
                || !StandAuraRenderRequests.inTheWorldsPass()) {
            return;
        }
        StandAuraRenderRequests.Decision decision =
                StandAuraRenderRequests.decisionFor(entity);
        float strength = decision.strength();
        if (!decision.render() || strength <= 0.0F) {
            return;
        }

        int color = StandAuraColors.forLiving(
                entity, decision.color());
        if (StandAuraMaskCompositor.queue(
                entity, color, strength, decision)) {
            return;
        }
        if (decision.mist()) {
            StandAuraMist.render(
                    entity,
                    color,
                    strength,
                    context::getBuffer,
                    context.partialTick(),
                    vertices -> context.renderModel(
                            vertices,
                            ClientUtil.MAX_LIGHT,
                            OverlayTexture.NO_OVERLAY,
                            -1));
            return;
        }

        int passes = StandAuraShellStyle.passCount();
        float width = StandAuraShellStyle.width(
                StandAuraDrawing.of(settings, decision.ofScene()), entity, context.partialTick());
        PoseStack poseStack = context.poseStack();
        // The Stands' path, composited after a shader pack's final image: a pack's entity program drops this
        // faint vertex alpha (Iris's 0.1 test) or ignores it and draws the shells opaque.
        VertexConsumer consumer = context.getBuffer(
                ModRenderTypes.standTranslucent(texture(entity)));
        int fallbackAlpha = Math.round(
                Math.min(settings.globalAlpha, 1.0F)
                        * 72.0F / passes * strength);
        for (int pass = 0; pass < passes; pass++) {
            float shellScale = StandAuraShellStyle.scale(
                    pass, passes, width);
            poseStack.pushPose();
            try {
                poseStack.scale(
                        shellScale, shellScale, shellScale);
                context.renderModel(
                        consumer,
                        ClientUtil.MAX_LIGHT,
                        OverlayTexture.NO_OVERLAY,
                        fallbackAlpha << 24 | color);
            }
            finally {
                poseStack.popPose();
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static ResourceLocation texture(LivingEntity entity) {
        EntityRenderer renderer = Minecraft.getInstance()
                .getEntityRenderDispatcher()
                .getRenderer(entity);
        return renderer.getTextureLocation(entity);
    }

    private static boolean isInvisibleToLocalPlayer(
            LivingEntity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null
                ? entity.isInvisibleTo(minecraft.player)
                : entity.isInvisible();
    }
}
