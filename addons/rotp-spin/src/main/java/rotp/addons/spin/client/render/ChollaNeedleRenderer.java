package rotp.addons.spin.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.cholla.ChollaNeedleEntity;

public final class ChollaNeedleRenderer extends EntityRenderer<ChollaNeedleEntity> {
    private static final ResourceLocation TEXTURE = SpinAddon.id("textures/entity/cholla_needle.png");

    public ChollaNeedleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(ChollaNeedleEntity needle) {
        return TEXTURE;
    }

    @Override
    public void render(ChollaNeedleEntity needle, float yaw, float partialTick, PoseStack poses,
            MultiBufferSource buffers, int light) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        int row = needle.isGolden() ? 8 : 0;
        poses.pushPose();
        try {
            // Two crossed 7 x 3 profiles follow the arrow axis at one texel per model unit.
            poses.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTick, needle.yRotO, needle.getYRot()) - 90));
            poses.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partialTick, needle.xRotO, needle.getXRot())));
            poses.scale(1F / 16, 1F / 16, 1F / 16);
            profile(poses.last(), out, light, row);
            poses.mulPose(Axis.XP.rotationDegrees(-90));
            profile(poses.last(), out, light, row);

            // Show the cut base when the player looks straight down the flight path.
            poses.translate(-4, 0, 0);
            poses.mulPose(Axis.YP.rotationDegrees(-90));
            var pose = poses.last();
            vertex(pose, out, light, -0.5F, -0.5F, 10, row + 3);
            vertex(pose, out, light, 0.5F, -0.5F, 11, row + 3);
            vertex(pose, out, light, 0.5F, 0.5F, 11, row + 2);
            vertex(pose, out, light, -0.5F, 0.5F, 10, row + 2);
        } finally {
            poses.popPose();
        }
        super.render(needle, yaw, partialTick, poses, buffers, light);
    }

    private static void profile(PoseStack.Pose pose, VertexConsumer out, int light, int row) {
        vertex(pose, out, light, -4, -1.5F, 1, row + 4);
        vertex(pose, out, light, 3, -1.5F, 8, row + 4);
        vertex(pose, out, light, 3, 1.5F, 8, row + 1);
        vertex(pose, out, light, -4, 1.5F, 1, row + 1);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer out, int light, float x, float y, int u, int v) {
        out.addVertex(pose, x, y, 0).setColor(-1).setUv(u / 16F, v / 16F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
    }
}
