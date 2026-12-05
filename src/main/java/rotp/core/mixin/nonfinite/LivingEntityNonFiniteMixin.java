package rotp.core.mixin.nonfinite;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.mechanics.NonFiniteGuard;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * No amount that is not finite reaches a creature's health or absorption, and saved ones are repaired as they are read:
 * health to the maximum, absorption to none.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityNonFiniteMixin {
	@Shadow public abstract float getMaxHealth();
	@Shadow public abstract float getAbsorptionAmount();

	@Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$refuseNonFiniteDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		if (NonFiniteGuard.refuses("damage", amount)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "heal", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$refuseNonFiniteHealing(float amount, CallbackInfo ci) {
		if (NonFiniteGuard.refuses("healing", amount)) {
			ci.cancel();
		}
	}

	@Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$refuseNonFiniteHealth(float health, CallbackInfo ci) {
		if (NonFiniteGuard.refuses("health", health)) {
			ci.cancel();
		}
	}

	// every writer of absorption ends here, the saved data's included; one already not finite is cleared
	@ModifyVariable(method = "internalSetAbsorptionAmount", at = @At("HEAD"), argsOnly = true)
	private float jojo_ripples$refuseNonFiniteAbsorption(float amount) {
		if (!NonFiniteGuard.refuses("absorption", amount)) {
			return amount;
		}
		float current = getAbsorptionAmount();
		return Float.isFinite(current) ? current : 0.0F;
	}

	@ModifyArg(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
	private float jojo_ripples$repairSavedHealth(float saved) {
		if (Float.isFinite(saved)) {
			return saved;
		}
		float max = getMaxHealth();
		NonFiniteGuard.repaired("health", this, saved, max);
		return max;
	}

	@ModifyArg(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;internalSetAbsorptionAmount(F)V"))
	private float jojo_ripples$repairSavedAbsorption(float saved) {
		if (Float.isFinite(saved)) {
			return saved;
		}
		NonFiniteGuard.repaired("absorption", this, saved, 0.0F);
		return 0.0F;
	}
}
