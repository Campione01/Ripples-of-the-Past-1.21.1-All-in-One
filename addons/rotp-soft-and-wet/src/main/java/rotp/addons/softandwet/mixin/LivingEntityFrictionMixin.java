package rotp.addons.softandwet.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.addons.softandwet.plunder.PlunderEvents;

@Mixin(LivingEntity.class)
abstract class LivingEntityFrictionMixin {
    @ModifyVariable(method = "travel", at = @At("HEAD"), argsOnly = true)
    private Vec3 softAndWet$modifyTravel(Vec3 input) {
        LivingEntity target = (LivingEntity) (Object) this;
        Vec3 adjusted = Encasement.adjustTravel(target, input);
        double scale = SoftAndWetTuning.PLUNDER_HORIZONTAL_INPUT;
        return PlunderEvents.hasFriction(target) ? adjusted.multiply(scale, 1, scale) : adjusted;
    }

    @ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/block/state/BlockState;getFriction(Lnet/minecraft/world/level/LevelReader;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/Entity;)F"))
    private float softAndWet$modifyFriction(float friction) {
        return PlunderEvents.hasFriction((LivingEntity) (Object) this)
                ? SoftAndWetTuning.PLUNDER_SLIPPERINESS : friction;
    }

    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void softAndWet$stopJump(CallbackInfo callback) {
        if (PlunderEvents.stopsJumping((LivingEntity) (Object) this)) {
            callback.cancel();
        }
    }
}
