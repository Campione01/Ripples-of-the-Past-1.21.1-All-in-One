package rotp.addons.ger.client;

import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.util.functions.ClientUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerFieldEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** The Disabler's domain. The evolution's field has nothing to be drawn here: its picture is client.evolution's. */
public final class GerFieldRenderer
        extends EntityRenderer<GerFieldEntity> {
    private static final ResourceLocation DISABLER_OUTER =
            GoldExperienceRequiemAddon.id(
                    "textures/effect/disabler.png");
    private static final ResourceLocation DISABLER_INNER =
            GoldExperienceRequiemAddon.id(
                    "textures/effect/disabler2.png");
    private static final int DOMAIN_LAT = 24;
    private static final int DOMAIN_LON = 36;
    private static final int DISABLER_EXPAND_TICKS = 8;
    private static final float DISABLER_FADE_IN_TICKS = 8.0F;
    private static final float DISABLER_FADE_OUT_TICKS = 4.0F;

    public GerFieldRenderer(
            EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(
            GerFieldEntity entity) {
        return DISABLER_OUTER;
    }

    @Override
    public void render(
            GerFieldEntity entity,
            float yRotation,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        if (entity.getKind() != GerFieldEntity.DISABLER) {
            return;
        }
        StandVisualContext visualContext =
                GerVisuals.forOwnerUuid(
                        entity.level(),
                        entity.getOwnerUuid(),
                        partialTick);
        float age = entity.level().getGameTime() + partialTick - entity.getCreatedAt();
        float standAlpha = visualContext != null
                ? visualContext.effectiveAlpha()
                : 0.0F;
        if (standAlpha <= 0.0F) {
            return;
        }

        MultiBufferSource standBuffer =
                AlphaMultiBufferSource.wrap(
                        buffer,
                        standAlpha);
        // 1.16 Disabler.drawDisablerVfx: two DomainUtil layers,
        // (radius, texture, uv speed, alpha, expand ticks); DomainRenderer
        // drew them with depthMask(false), so they blend, never hide.
        drawDisablerDomain(
                poseStack,
                standBuffer.getBuffer(
                        ModRenderTypes.standEmissiveNoDepthWrite(
                                DISABLER_OUTER)),
                entity.getRadius(),
                0.0039999997F,
                0.7F,
                DISABLER_EXPAND_TICKS,
                age);
        drawDisablerDomain(
                poseStack,
                standBuffer.getBuffer(
                        ModRenderTypes.standEmissiveNoDepthWrite(
                                DISABLER_INNER)),
                entity.getRadius() * 0.8F,
                0.005F,
                0.5F,
                (int) (DISABLER_EXPAND_TICKS * 0.8F),
                age);
        super.render(
                entity,
                yRotation,
                partialTick,
                poseStack,
                standBuffer,
                ClientUtil.MAX_LIGHT);
    }

    // The field entity is 0.1 wide: vanilla would cull its 20-block
    // domain by that box and stop drawing it 6.4 blocks away.
    @Override
    public boolean shouldRender(
            GerFieldEntity entity,
            Frustum frustum,
            double cameraX,
            double cameraY,
            double cameraZ) {
        return frustum.isVisible(entity.getBoundingBox()
                .inflate(entity.getRadius() * 2.0F));
    }

    // 1.16 DomainInstance (no keep, no close, fade in 8, fade out 4) drawn
    // as DomainRenderer.renderTexturedSphere: a double-sided 24 x 36
    // sphere around the cast position whose texture scrolls along u.
    private static void drawDisablerDomain(
            PoseStack poseStack,
            VertexConsumer vertices,
            float maxRadius,
            float uvSpeed,
            float baseAlpha,
            int expandTicks,
            float age) {
        float elapsed = Math.max(0.0F, age);
        float radius = elapsed < expandTicks
                ? maxRadius * (1.0F - (float) Math.pow(
                        1.0F - elapsed / expandTicks, 3.0D))
                : maxRadius;
        float fadeIn = Mth.clamp(
                elapsed / DISABLER_FADE_IN_TICKS, 0.0F, 1.0F);
        float fadeOut = 1.0F - Mth.clamp(
                (elapsed - expandTicks) / DISABLER_FADE_OUT_TICKS,
                0.0F, 1.0F);
        int alpha = Mth.clamp(
                Math.round(255.0F * baseAlpha * fadeIn * fadeOut),
                0, 255);
        if (radius <= 0.001F || alpha <= 0) {
            return;
        }
        float uScroll = -elapsed * uvSpeed;
        PoseStack.Pose pose = poseStack.last();
        for (int i = 0; i < DOMAIN_LAT; i++) {
            float v0 = i / (float) DOMAIN_LAT;
            float v1 = (i + 1) / (float) DOMAIN_LAT;
            double phi0 = (v0 - 0.5D) * Math.PI;
            double phi1 = (v1 - 0.5D) * Math.PI;
            float y0 = (float) Math.sin(phi0) * radius;
            float y1 = (float) Math.sin(phi1) * radius;
            float c0 = (float) Math.cos(phi0) * radius;
            float c1 = (float) Math.cos(phi1) * radius;
            for (int j = 0; j < DOMAIN_LON; j++) {
                float u0 = j / (float) DOMAIN_LON;
                float u1 = (j + 1) / (float) DOMAIN_LON;
                double theta0 = u0 * Math.PI * 2.0D;
                double theta1 = u1 * Math.PI * 2.0D;
                float cos0 = (float) Math.cos(theta0);
                float sin0 = (float) Math.sin(theta0);
                float cos1 = (float) Math.cos(theta1);
                float sin1 = (float) Math.sin(theta1);
                domainVertex(pose, vertices, c0 * cos0, y0, c0 * sin0,
                        u0 + uScroll, v0, alpha);
                domainVertex(pose, vertices, c1 * cos0, y1, c1 * sin0,
                        u0 + uScroll, v1, alpha);
                domainVertex(pose, vertices, c1 * cos1, y1, c1 * sin1,
                        u1 + uScroll, v1, alpha);
                domainVertex(pose, vertices, c0 * cos1, y0, c0 * sin1,
                        u1 + uScroll, v0, alpha);
            }
        }
    }

    private static void domainVertex(
            PoseStack.Pose pose,
            VertexConsumer vertices,
            float x,
            float y,
            float z,
            float u,
            float v,
            int alpha) {
        vertices.addVertex(pose.pose(), x, y, z)
                .setColor(255, 255, 255, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(ClientUtil.MAX_LIGHT)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
}
