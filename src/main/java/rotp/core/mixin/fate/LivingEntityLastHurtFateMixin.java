package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.subsystems.fate.FateRuntime;

/**
 * A blow that delivered a fated result leaves the hurt cooldown of the fated amount, as the foreseen blow did: within the
 * cooldown a later blow deals only what it has beyond that amount.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityLastHurtFateMixin {
	@WrapMethod(method = "hurt")
	private boolean jojo_ripples$fatedHurtCooldown(DamageSource source, float amount, Operation<Boolean> original) {
		if (!FateRuntime.guarding) {
			return original.call(source, amount);
		}
		LivingEntity self = (LivingEntity) (Object) this;
		float before = self.lastHurt;
		boolean cooling = self.invulnerableTime > 10 && !source.is(DamageTypeTags.BYPASSES_COOLDOWN);
		boolean hurt = original.call(source, amount);
		Float fated = FateRuntime.takeFatedHurt(self);
		if (fated != null) {
			self.lastHurt = cooling ? before + fated : fated;
		}
		return hurt;
	}
}
