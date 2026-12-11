package rotp.addons.lonesomeme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import rotp.addons.lonesomeme.arm.RopeArmEntity;

/** Donor RopeArmRenderer: the owner's own right arm and held item, aimed where the owner looks. */
public final class RopeArmRenderer extends EntityRenderer<RopeArmEntity> {
    public RopeArmRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(RopeArmEntity arm, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
            int light) {
        Minecraft mc = Minecraft.getInstance();
        boolean seenThrough = mc.getCameraEntity() == arm && mc.options.getCameraType().isFirstPerson();
        if (!seenThrough && arm.getOwner() instanceof AbstractClientPlayer owner) {
            float yRot = Mth.rotLerp(partialTick, owner.yRotO, owner.getYRot());
            float xRot = Mth.lerp(partialTick, owner.xRotO, owner.getXRot());
            PlayerPartsRenderer.renderArm(owner, yRot, xRot, poseStack, buffers, light);
        }
        super.render(arm, yaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(RopeArmEntity arm) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
