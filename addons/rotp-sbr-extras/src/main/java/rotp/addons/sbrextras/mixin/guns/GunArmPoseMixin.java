package rotp.addons.sbrextras.mixin.guns;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.client.guns.GunPoses;

@Mixin(HumanoidModel.class)
abstract class GunArmPoseMixin {
    // PlayerModel copies the final arm rotations to sleeves after this call.
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void sbrExtras$pose(LivingEntity entity, float limbSwing, float amount, float age,
            float yaw, float pitch, CallbackInfo ci) {
        GunPoses.arms((HumanoidModel<?>) (Object) this, entity, age - entity.tickCount);
    }
}
