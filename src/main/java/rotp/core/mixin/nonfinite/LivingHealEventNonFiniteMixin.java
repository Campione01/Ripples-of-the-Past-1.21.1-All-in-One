package rotp.core.mixin.nonfinite;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.mechanics.NonFiniteGuard;

import net.neoforged.neoforge.event.entity.living.LivingHealEvent;

/** A listener's healing amount that is not finite is refused; the heal keeps the amount it had. */
@Mixin(value = LivingHealEvent.class, remap = false)
public abstract class LivingHealEventNonFiniteMixin {
	@Inject(method = "setAmount", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$refuseNonFiniteHealing(float amount, CallbackInfo ci) {
		if (NonFiniteGuard.refuses("the amount of a heal", amount)) {
			ci.cancel();
		}
	}
}
