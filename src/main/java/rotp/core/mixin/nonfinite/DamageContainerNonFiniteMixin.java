package rotp.core.mixin.nonfinite;

import java.util.EnumMap;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import rotp.core.mechanics.NonFiniteGuard;

import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

/**
 * The blow being taken stays a number. A listener's amount that is not finite is refused and the blow keeps what it
 * had (a killing blow of Float.MAX_VALUE that a bonus multiplies stays killing); a reduction that would leave it not
 * finite, as the armour step's own {@code Infinity - Infinity} does, is no reduction.
 */
@Mixin(value = DamageContainer.class, remap = false)
public abstract class DamageContainerNonFiniteMixin {
	@Shadow private float newDamage;
	@Shadow private float blockedDamage;
	@Shadow private float shieldDamage;
	@Shadow @Final private EnumMap<DamageContainer.Reduction, Float> reductions;

	@Inject(method = "setNewDamage", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$refuseNonFiniteDamage(float damage, CallbackInfo ci) {
		if (NonFiniteGuard.refuses("the damage of a blow being taken", damage)) {
			ci.cancel();
		}
	}

	@WrapMethod(method = "setReduction")
	private void jojo_ripples$refuseNonFiniteReduction(DamageContainer.Reduction reduction, float amount,
			Operation<Void> original) {
		float before = newDamage;
		original.call(reduction, amount);
		float reduced = reductions.getOrDefault(reduction, 0.0F);
		if (!Float.isFinite(reduced) || !Float.isFinite(newDamage)) {
			NonFiniteGuard.refuses("a reduction of a blow being taken", Float.isFinite(reduced) ? newDamage : reduced);
			reductions.put(reduction, 0.0F);
			newDamage = Float.isFinite(before) ? before : 0.0F;
		}
	}

	@WrapMethod(method = "setBlockedDamage")
	private void jojo_ripples$refuseNonFiniteBlock(LivingShieldBlockEvent event, Operation<Void> original) {
		float before = newDamage;
		original.call(event);
		if (!Float.isFinite(blockedDamage) || !Float.isFinite(newDamage)) {
			NonFiniteGuard.refuses("the blocked part of a blow being taken", Float.isFinite(blockedDamage) ? newDamage : blockedDamage);
			blockedDamage = 0.0F;
			newDamage = Float.isFinite(before) ? before : 0.0F;
		}
		if (!Float.isFinite(shieldDamage)) {
			shieldDamage = 0.0F;
		}
	}
}
