package rotp.addons.sbrextras.mixin.cigarettes;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.client.cigarettes.CigarettePose;

@Mixin(HumanoidModel.class)
public abstract class CigaretteArmMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void extras$raise(LivingEntity user, float swing, float amount, float age, float yaw,
            float pitch, CallbackInfo ci) {
        if (CigarettePose.smoking(user)) {
            CigarettePose.raiseArm((HumanoidModel<?>) (Object) this, user, age - user.tickCount);
        }
    }
}
