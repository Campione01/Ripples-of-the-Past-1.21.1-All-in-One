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
import net.minecraft.world.phys.Vec3;
import rotp.addons.lonesomeme.arm.ArmPose;
import rotp.addons.lonesomeme.arm.RopeArmEntity;

/** The owner's main arm and held item, the palm on the rope, aimed where the owner looks. */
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
            Vec3 look = Vec3.directionFromRotation(xRot, yRot);
            Vec3 aim = ArmPose.aim(arm.level(), arm.getPalm(partialTick), look);
            if (aim != look) {
                yRot = (float) (Mth.atan2(-aim.x, aim.z) * Mth.RAD_TO_DEG);
                xRot = (float) (Mth.atan2(-aim.y, aim.horizontalDistance()) * Mth.RAD_TO_DEG);
            }
            PlayerPartsRenderer.renderArm(owner, yRot, xRot, poseStack, buffers, light, partialTick);
        }
        super.render(arm, yaw, partialTick, poseStack, buffers, light);
    }

    // The dispatcher has put the arm on the straight piece between its last two places.
    @Override
    public Vec3 getRenderOffset(RopeArmEntity arm, float partialTick) {
        return arm.getPalm(partialTick).subtract(Mth.lerp((double) partialTick, arm.xOld, arm.getX()),
                Mth.lerp((double) partialTick, arm.yOld, arm.getY()), Mth.lerp((double) partialTick, arm.zOld, arm.getZ()));
    }

    @Override
    public ResourceLocation getTextureLocation(RopeArmEntity arm) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
