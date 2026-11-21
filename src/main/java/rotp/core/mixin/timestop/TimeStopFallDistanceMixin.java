package rotp.core.mixin.timestop;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import rotp.core.subsystems.timestop.TimeStopTravel;

@Mixin(Entity.class)
public abstract class TimeStopFallDistanceMixin {
    @Inject(method = "checkFallDamage", at = @At("HEAD"), cancellable = true)
    private void jojo_ripples$skipStoppedTimeFall(double y, boolean onGround, BlockState state, BlockPos pos, CallbackInfo ci) {
        if ((Object) this instanceof LivingEntity living && TimeStopTravel.gravityOff(living)) {
            living.resetFallDistance();
            ci.cancel();
        }
    }
}
