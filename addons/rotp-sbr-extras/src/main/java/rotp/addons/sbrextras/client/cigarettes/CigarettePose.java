package rotp.addons.sbrextras.client.cigarettes;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.sbrextras.cigarettes.CigaretteItem;
import rotp.core.api.client.render.BodyJoints;

public final class CigarettePose implements IClientItemExtensions {
    public static boolean smoking(LivingEntity user) {
        return user.isUsingItem() && user.getUseItem().getItem() instanceof CigaretteItem;
    }

    public static HumanoidArm arm(LivingEntity user) {
        return user.getUsedItemHand() == InteractionHand.MAIN_HAND ? user.getMainArm() : user.getMainArm().getOpposite();
    }

    private static float raise(LivingEntity user, float partial) {
        float t = Mth.clamp((user.getTicksUsingItem() + partial) / 7F, 0F, 1F);
        return t * t * (3F - 2F * t);
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm side,
            ItemStack stack, float partial, float equip, float swing) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null || mc.getCameraEntity() != player
                || !mc.options.getCameraType().isFirstPerson() || !smoking(player) || arm(player) != side) {
            return false;
        }
        float t = raise(player, partial);
        int sign = side == HumanoidArm.RIGHT ? 1 : -1;
        pose.translate(sign * Mth.lerp(t, 0.56F, 0.18F), Mth.lerp(t, -0.52F, -0.37F) - equip * 0.6F,
                Mth.lerp(t, -0.72F, -0.60F));
        return true;
    }

    public static void raiseArm(HumanoidModel<?> model, LivingEntity user, float partial) {
        boolean right = arm(user) == HumanoidArm.RIGHT;
        ModelPart hand = right ? model.rightArm : model.leftArm;
        ModelPart head = model.head;
        int sign = right ? -1 : 1;
        Vector3f direction = new Vector3f(sign * 4.1F, -1.65F, -8.4F)
                .rotate(new Quaternionf().rotationZYX(head.zRot, head.yRot, head.xRot))
                .add(head.x, head.y, head.z).sub(hand.x + sign, hand.y, hand.z).normalize();
        float t = raise(user, partial);
        hand.xRot = Mth.lerp(t, hand.xRot, -(float) Math.acos(direction.y));
        hand.yRot = Mth.lerp(t, hand.yRot, (float) Mth.atan2(-direction.x, -direction.z));
        hand.zRot = Mth.lerp(t, hand.zRot, 0F);
    }

    /** Interpolate rigid transforms in model space. The filter follows the head at the end of the draw. */
    public static void render(HumanoidModel<?> model, LivingEntity user, ItemStack stack, HumanoidArm side,
            PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        boolean left = side == HumanoidArm.LEFT;
        int sign = left ? 1 : -1;
        float t = smoking(user) && arm(user) == side ? raise(user, partial) : 0F;
        PoseStack grip = new PoseStack();
        model.translateToHand(side, grip);
        grip.mulPose(Axis.XP.rotationDegrees(-90F));
        grip.mulPose(Axis.YP.rotationDegrees(180F));
        grip.translate(-sign / 16F, 3.5F / 16F, -9F / 16F);
        grip.mulPose(Axis.ZP.rotationDegrees(90F));
        Vector3f position = grip.last().pose().getTranslation(new Vector3f());
        Quaternionf rotation = grip.last().pose().getUnnormalizedRotation(new Quaternionf());
        if (t > 0) {
            PoseStack lips = new PoseStack();
            BodyJoints.toChest(model, lips);
            model.head.translateAndRotate(lips);
            lips.translate(sign * 0.7F / 16F, -1.8F / 16F, -4F / 16F);
            lips.mulPose(Axis.YP.rotationDegrees(90F - sign * 20F));
            lips.mulPose(Axis.ZP.rotationDegrees(9F));
            lips.translate(2.5F / 16F, 0, 0);
            // Follow the moving palm first, then settle the filter against the lips.
            float settle = Mth.clamp((t - 0.55F) / 0.45F, 0F, 1F);
            position.lerp(lips.last().pose().getTranslation(new Vector3f()), settle * settle * (3F - 2F * settle));
            rotation.slerp(lips.last().pose().getUnnormalizedRotation(new Quaternionf()), t);
        }
        pose.pushPose();
        pose.translate(position.x, position.y, position.z);
        pose.mulPose(rotation);
        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(user, stack,
                left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                left, pose, buffers, light);
        pose.popPose();
    }
}
