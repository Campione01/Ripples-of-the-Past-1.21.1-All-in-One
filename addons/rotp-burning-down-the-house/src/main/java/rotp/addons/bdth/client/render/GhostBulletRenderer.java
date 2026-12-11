package rotp.addons.bdth.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import rotp.addons.bdth.entity.GhostBulletEntity;
import rotp.addons.bdth.ghost.GhostShape;
import rotp.core.client.ClientGlobals;

public class GhostBulletRenderer extends EntityRenderer<GhostBulletEntity> {
    private static final GhostShape SHAPE = GhostShape.builder().glowBox(-0.03F, -0.03F, -0.25F, 0.03F, 0.03F, 0.25F, 0xCFF3FF).build();

    public GhostBulletRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(GhostBulletEntity bullet, float yaw, float partialTick, PoseStack matrix, MultiBufferSource buffer, int light) {
        if (!ClientGlobals.canSeeStands) {
            return;
        }
        matrix.pushPose();
        matrix.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTick, bullet.yRotO, bullet.getYRot())));
        matrix.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partialTick, bullet.xRotO, bullet.getXRot())));
        GhostBoxRenderer.render(matrix, buffer.getBuffer(RenderType.entityTranslucent(GhostObjectRenderer.WHITE)), SHAPE, light, 0.9F, 1.0F);
        matrix.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(GhostBulletEntity bullet) {
        return GhostObjectRenderer.WHITE;
    }
}
