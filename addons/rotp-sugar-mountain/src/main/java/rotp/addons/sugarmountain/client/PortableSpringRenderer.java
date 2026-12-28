package rotp.addons.sugarmountain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import rotp.addons.sugarmountain.PortableSpring;
import rotp.addons.sugarmountain.SugarMountainAddon;

final class PortableSpringRenderer extends EntityRenderer<PortableSpring> {
    private static final ResourceLocation TEXTURE = SugarMountainAddon.id("textures/entity/portable_spring.png");
    private final ModelPart root;

    PortableSpringRenderer(EntityRendererProvider.Context context) {
        super(context);
        root = context.bakeLayer(PortableSpringModel.LAYER);
    }

    @Override
    public ResourceLocation getTextureLocation(PortableSpring spring) {
        return TEXTURE;
    }

    @Override
    public void render(PortableSpring spring, float yaw, float partial, PoseStack pose, MultiBufferSource buffer, int light) {
        float age = spring.tickCount + partial;
        root.getChild("leaves").zRot = 0.05F * Mth.sin(age * 0.1F);
        root.getChild("ripple").y = -1.1F + 0.06F * Mth.sin(age * 0.18F);
        pose.pushPose();
        pose.scale(-1, -1, 1);
        root.render(pose, buffer.getBuffer(RenderType.entityCutout(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(spring, yaw, partial, pose, buffer, light);
    }
}
