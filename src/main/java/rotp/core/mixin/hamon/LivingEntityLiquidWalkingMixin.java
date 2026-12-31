package rotp.core.mixin.hamon;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.impl.powers.hamon.HamonMovementHelper;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;

@Mixin(LivingEntity.class)
public abstract class LivingEntityLiquidWalkingMixin {
	// Entity.move does the standing (EntityLiquidWalkingMixin); this gives the liquid its shape under a sneaking walker,
	// whom the edge rule would hold fast. In a liquid it must stay false: travel would move a swimmer as in the air.
	@Inject(method = "canStandOnFluid", at = @At("RETURN"), cancellable = true)
	private void jojo_ripples$hamonLiquidWalking(FluidState fluidState, CallbackInfoReturnable<Boolean> cir) {
		LivingEntity entity = (LivingEntity) (Object) this;
		if (!cir.getReturnValue() && !entity.isInFluidType() && HamonMovementHelper.onLiquidWalkingEvent(entity, fluidState)) {
			cir.setReturnValue(true);
		}
	}
}
