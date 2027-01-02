package rotp.core.client.entityrender.stand.aura;

import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Stand render-layer owner for the integrated StandAuraFx effect. */
public final class StandAuraLayer<
        T extends StandEntity,
        S extends StandEntityRenderState,
        M extends StandEntityModel<T, S>>
        extends RenderLayer<T, M> {
    private final StandEntityRenderer<T, S, M> renderer;

    public StandAuraLayer(StandEntityRenderer<T, S, M> renderer) {
        super(renderer);
        this.renderer = renderer;
    }

    @SuppressWarnings("unchecked")
    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            T entity,
            float walkAnimPos,
            float walkAnimSpeed,
            float partialTick,
            float ticks,
            float headYRotation,
            float headXRotation) {
        StandAuraSettings settings =
                ClientModSettings.getSettingsReadOnly().standAura;
        StandEntityRenderState state =
                RenderStateCrutches.currentStandEntityRenderState;
        if (!settings.visible()
                || EntityMaskPostEffect.isCapturePass()
                || state == null
                || state.drawsArmsAlone()
                || state.alpha <= 0.0F
                || state.isInvisibleToPlayer
                        && !state.visibleForSpectator
                || !StandAuraRenderRequests.inTheWorldsPass()) {
            return;
        }

        StandAuraRenderRequests.Decision decision =
                StandAuraRenderRequests.decisionFor(entity,
                        state.skin == null || state.skin.drawsAura());
        if (!decision.render()) {
            return;
        }
        float alpha = state.visualContext != null
                ? state.visualContext.effectiveAlpha()
                : state.alpha;
        alpha *= decision.strength();
        // the aura is the body's: it goes with an outlined or left out body too, whose arms stay
        alpha *= state.bodyOutlineShare();
        if (alpha <= 0.0F) {
            return;
        }

        int color = StandAuraColors.forStand(
                entity, state.skin, decision.color());
        if (StandAuraMaskCompositor.queue(
                entity, color, alpha, decision)) {
            return;
        }

        M model = getParentModel();
        if (decision.mist()) {
            StandAuraMist.render(
                    entity,
                    color,
                    alpha,
                    buffer::getBuffer,
                    partialTick,
                    vertices -> model.renderClassicLayerToBuffer(
                            poseStack,
                            vertices,
                            ClientUtil.MAX_LIGHT,
                            OverlayTexture.NO_OVERLAY,
                            0xFFFFFFFF));
            return;
        }
        S typedState = (S) state;
        ResourceLocation texture =
                renderer.getTextureLocation(typedState);
        int passes = StandAuraShellStyle.passCount();
        float width = StandAuraShellStyle.width(
                StandAuraDrawing.of(settings, decision.ofScene()), entity, partialTick);
        float fallbackAlpha = alpha
                * Math.min(settings.globalAlpha, 1.0F)
                * 0.28F / passes;
        MultiBufferSource alphaBuffer =
                AlphaMultiBufferSource.wrap(buffer, fallbackAlpha);
        VertexConsumer consumer = alphaBuffer.getBuffer(
                ModRenderTypes.standTranslucent(texture, false));
        for (int pass = 0; pass < passes; pass++) {
            float shellScale = StandAuraShellStyle.scale(
                    pass, passes, width);
            poseStack.pushPose();
            try {
                poseStack.scale(
                        shellScale, shellScale, shellScale);
                model.renderClassicLayerToBuffer(
                        poseStack,
                        consumer,
                        ClientUtil.MAX_LIGHT,
                        OverlayTexture.NO_OVERLAY,
                        0xFF000000 | color);
            }
            finally {
                poseStack.popPose();
            }
        }
    }
}
