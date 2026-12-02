package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(LivingEntity.class)
public abstract class LivingEntityTimeFlowItemUseMixin {
	@Unique private double jojo_ripples$itemUseFraction;
	@Unique private boolean jojo_ripples$holdItemUseStep;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;updatingUsingItem()V"))
	private void jojo_ripples$advanceFieldItemUse(LivingEntity entity, Operation<Void> original) {
		float rate = TimeFlowPlayerActions.actionRate(entity);
		if (rate == 1.0F || !entity.isUsingItem()) {
			original.call(entity);
			return;
		}

		double elapsed = jojo_ripples$itemUseFraction + rate;
		int steps = (int) elapsed;
		jojo_ripples$itemUseFraction = elapsed - steps;
		if (steps == 0) {
			// Check that the held stack still matches, even on ticks that advance no use time.
			jojo_ripples$holdItemUseStep = true;
			try {
				original.call(entity);
			}
			finally {
				jojo_ripples$holdItemUseStep = false;
			}
			return;
		}
		for (int step = 0; step < steps && entity.isUsingItem(); step++) {
			original.call(entity);
		}
	}

	@WrapOperation(method = "updatingUsingItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;updateUsingItem(Lnet/minecraft/world/item/ItemStack;)V"))
	private void jojo_ripples$holdFieldItemUseStep(LivingEntity entity, ItemStack stack, Operation<Void> original) {
		if (!jojo_ripples$holdItemUseStep) {
			original.call(entity, stack);
		}
	}

	@Inject(method = "stopUsingItem", at = @At("HEAD"))
	private void jojo_ripples$clearItemUseFraction(CallbackInfo ci) {
		jojo_ripples$itemUseFraction = 0.0;
	}
}
