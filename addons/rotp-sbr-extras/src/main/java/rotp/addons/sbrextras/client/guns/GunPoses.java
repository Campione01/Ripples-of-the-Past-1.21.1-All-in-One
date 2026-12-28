package rotp.addons.sbrextras.client.guns;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import rotp.addons.sbrextras.guns.GunItem;
import rotp.addons.sbrextras.guns.GunKind;
import rotp.addons.sbrextras.guns.GunState;

public final class GunPoses implements IClientItemExtensions {
    private static float lift(GunKind kind, GunState state, long now, float partial) {
        if (state.lastShotTick() < 0) return 0;
        float age = now - state.lastShotTick() + partial;
        float length = Math.min(6, state.cooldownEndTick() - state.lastShotTick());
        if (age < 0 || age >= length) return 0;
        float decay = 1 - age / length;
        return decay * decay * peak(kind);
    }

    private static float peak(GunKind kind) {
        return switch (kind) {
            case REVOLVER -> 12;
            case SHOTGUN -> 18;
            case WINCHESTER -> 10;
        };
    }

    private static float reload(GunItem gun, ItemStack stack, LivingEntity user, float partial) {
        GunState state = GunState.of(stack);
        if (!state.reloading()) return 0;
        float elapsed = user.level().getGameTime() - state.reloadStartTick() + partial;
        float progress = Mth.clamp(elapsed / gun.reloadDuration(stack, user.level()), 0, 1);
        return Mth.sin(progress * Mth.PI);
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer user, HumanoidArm arm,
            ItemStack stack, float partial, float equip, float swing) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null || user != mc.player
                || mc.getCameraEntity() != user || !mc.options.getCameraType().isFirstPerson()) return false;
        GunItem gun = (GunItem) stack.getItem();
        float sign = arm == HumanoidArm.RIGHT ? 1 : -1;
        float kick = lift(gun.kind(), GunState.of(stack), mc.level.getGameTime(), partial);
        float aim = GunClient.aim(user, stack, partial);
        float load = reload(gun, stack, user, partial);
        float yaw = switch (gun.kind()) {
            case REVOLVER -> 10;
            case SHOTGUN -> 7;
            case WINCHESTER -> 8;
        };
        pose.translate(sign * (.56F - .41F * aim - .15F * load), -.52F - .6F * equip + .23F * aim,
                -.72F + .09F * kick / peak(gun.kind()) + (gun.kind() == GunKind.REVOLVER ? .16F : -.12F) * aim);
        pose.mulPose(Axis.XP.rotationDegrees(kick + 3 * aim + 22 * load));
        pose.mulPose(Axis.YP.rotationDegrees(sign * (-yaw * aim + 23 * load)));
        pose.mulPose(Axis.ZP.rotationDegrees(sign * -39 * load));
        return true;
    }

    public static void arms(HumanoidModel<?> model, LivingEntity user, float partial) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = user.getItemInHand(hand);
            if (!(stack.getItem() instanceof GunItem gun)) continue;
            boolean right = (hand == InteractionHand.MAIN_HAND) == (user.getMainArm() == HumanoidArm.RIGHT);
            var arm = right ? model.rightArm : model.leftArm;
            int sign = right ? 1 : -1;
            float kick = lift(gun.kind(), GunState.of(stack), user.level().getGameTime(), partial) * Mth.DEG_TO_RAD;
            float load = reload(gun, stack, user, partial);
            boolean longGun = gun.kind() != GunKind.REVOLVER;
            arm.xRot = model.head.xRot - Mth.HALF_PI - kick - .32F * load;
            arm.yRot = model.head.yRot - sign * ((longGun ? .24F : .10F) + .28F * load);
            arm.zRot = sign * .48F * load;
            var other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            if ((longGun || load > 0) && user.getItemInHand(other).isEmpty()) {
                var support = right ? model.leftArm : model.rightArm;
                float blend = longGun ? 1 : load;
                support.xRot = Mth.lerp(blend, support.xRot, model.head.xRot - 1.43F - .65F * kick);
                support.yRot = Mth.lerp(blend, support.yRot, model.head.yRot + sign * (.64F + .18F * load));
            }
        }
    }
}
