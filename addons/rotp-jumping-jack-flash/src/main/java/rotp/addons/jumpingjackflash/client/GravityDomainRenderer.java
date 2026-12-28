package rotp.addons.jumpingjackflash.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.jumpingjackflash.JumpingJackFlashAddon;
import rotp.addons.jumpingjackflash.entity.GravityDomainEntity;
import rotp.core.client.rendertype.ModRenderTypes;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// 1.16 DomainClientState/DomainRenderer: two white solid spheres drawn
// blended, without culling and without depth writes, so the dome also
// shows from inside, where the domain's owner always stands. A shader
// pack drew a position-colour type of our own as an opaque white band
// and whitened the terrain inside; the core's queued type keeps the look.
public final class GravityDomainRenderer
        extends EntityRenderer<GravityDomainEntity> {
    private static final int LATITUDE_SEGMENTS = 48;
    private static final int LONGITUDE_SEGMENTS = 72;
    private static final ResourceLocation TEXTURE =
            JumpingJackFlashAddon.id(
                    "textures/entity/stand/jumping_jack_flash.png");
    private static final ResourceLocation WHITE =
            ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public GravityDomainRenderer(
            EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(
            GravityDomainEntity entity) {
        return TEXTURE;
    }

    @Override
    public void render(
            GravityDomainEntity entity,
            float yRotation,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        drawDome(
                poseStack.last(),
                buffer,
                entity.currentRadius(partialTick),
                entity.currentAlphaFactor(partialTick));
        super.render(
                entity,
                yRotation,
                partialTick,
                poseStack,
                buffer,
                packedLight);
    }

    static void drawDome(
            PoseStack.Pose pose,
            MultiBufferSource buffer,
            float radius,
            float alphaFactor) {
        if (radius <= 0.001F || alphaFactor <= 0.001F) {
            return;
        }
        VertexConsumer vertices = buffer.getBuffer(
                ModRenderTypes.standEmissiveNoDepthWrite(WHITE));
        drawSphere(
                pose,
                vertices,
                radius - 0.1F,
                alpha(180.0F * alphaFactor));
        drawSphere(
                pose,
                vertices,
                radius,
                alpha(220.0F * alphaFactor * 0.3F));
    }

    private static int alpha(float value) {
        return Mth.clamp(Math.round(value), 0, 255);
    }

    private static void drawSphere(
            PoseStack.Pose pose,
            VertexConsumer vertices,
            float radius,
            int alpha) {
        if (radius <= 0.001F || alpha <= 0) {
            return;
        }
        for (int latitude = 0;
                latitude < LATITUDE_SEGMENTS;
                latitude++) {
            float v0 = latitude / (float) LATITUDE_SEGMENTS;
            float v1 = (latitude + 1) / (float) LATITUDE_SEGMENTS;
            float phi0 = (v0 - 0.5F) * Mth.PI;
            float phi1 = (v1 - 0.5F) * Mth.PI;
            float y0 = Mth.sin(phi0) * radius;
            float y1 = Mth.sin(phi1) * radius;
            float ring0 = Mth.cos(phi0) * radius;
            float ring1 = Mth.cos(phi1) * radius;
            for (int longitude = 0;
                    longitude < LONGITUDE_SEGMENTS;
                    longitude++) {
                float angle0 = Mth.TWO_PI * longitude
                        / LONGITUDE_SEGMENTS;
                float angle1 = Mth.TWO_PI * (longitude + 1)
                        / LONGITUDE_SEGMENTS;
                vertex(pose, vertices,
                        Mth.cos(angle0) * ring0, y0,
                        Mth.sin(angle0) * ring0, alpha);
                vertex(pose, vertices,
                        Mth.cos(angle0) * ring1, y1,
                        Mth.sin(angle0) * ring1, alpha);
                vertex(pose, vertices,
                        Mth.cos(angle1) * ring1, y1,
                        Mth.sin(angle1) * ring1, alpha);
                vertex(pose, vertices,
                        Mth.cos(angle1) * ring0, y0,
                        Mth.sin(angle1) * ring0, alpha);
            }
        }
    }

    private static void vertex(
            PoseStack.Pose pose,
            VertexConsumer vertices,
            float x,
            float y,
            float z,
            int alpha) {
        float length = Math.max(Mth.sqrt(x * x + y * y + z * z), 1.0E-4F);
        vertices.addVertex(pose.pose(), x, y, z)
                .setColor(255, 255, 255, alpha)
                .setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, x / length, y / length, z / length);
    }
}
