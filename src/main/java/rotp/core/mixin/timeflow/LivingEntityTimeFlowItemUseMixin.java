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

import rotp.core.subsystems.time.TimeFlowItemUse;
import rotp.core.subsystems.time.TimeFlowPlayerActions;
import rotp.core.subsystems.time.TimeFlowProgress;

@Mixin(LivingEntity.class)
public abstract class LivingEntityTimeFlowItemUseMixin implements TimeFlowItemUse {
	@Unique private double jojo_ripples$itemUseFraction;
	// The rate the last tick advanced the use by: a frame between two ticks draws that advance.
	@Unique private float jojo_ripples$itemUseStepRate = 1.0F;
	@Unique private boolean jojo_ripples$holdItemUseStep;

	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;updatingUsingItem()V"))
	private void jojo_ripples$advanceFieldItemUse(LivingEntity entity, Operation<Void> original) {
		if (!entity.isUsingItem()) {
			// A client's copy can end a use without stopUsingItem (the synced flag): no fraction outlives it.
			jojo_ripples$itemUseFraction = 0.0;
			jojo_ripples$itemUseStepRate = 1.0F;
			original.call(entity);
			return;
		}
		float rate = TimeFlowPlayerActions.actionRate(entity);
		jojo_ripples$itemUseStepRate = rate;
		if (rate == 1.0F) {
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
		jojo_ripples$itemUseStepRate = 1.0F;
	}

	@Override
	public float jojo_ripples$itemUsePartialTick(float partialTick) {
		return TimeFlowProgress.usePartialTick(jojo_ripples$itemUseFraction, jojo_ripples$itemUseStepRate, partialTick);
	}
}
