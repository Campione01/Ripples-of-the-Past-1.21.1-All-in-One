package rotp.core.mixin.powerimmunity;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.outside.OutsideKills;
import rotp.core.subsystems.powerimmunity.GuardedWrites;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(LivingEntity.class)
public abstract class LivingEntityAbilityGuardMixin {
	@WrapMethod(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z")
	private boolean jojo_ripples$trackVanillaHurt(DamageSource source, float amount, Operation<Boolean> original) {
		LivingEntity target = (LivingEntity) (Object) this;
		boolean landed = false;
		PowerAbilityGuards.beginHurt(target);
		try {
			landed = original.call(source, amount);
			return landed;
		}
		finally {
			PowerAbilityGuards.endHurt(target, landed);
		}
	}

	@WrapMethod(method = "knockback(DDD)V")
	private void jojo_ripples$guardKnockback(double strength, double x, double z, Operation<Void> original) {
		LivingEntity target = (LivingEntity) (Object) this;
		if (GuardedWrites.refusesKnockback(target, strength, "LivingEntity#knockback")) return;
		boolean tracking = PowerAbilityGuards.beginKnockback(target);
		try {
			original.call(strength, x, z);
		}
		finally {
			if (tracking) PowerAbilityGuards.endKnockback(target);
		}
	}

	// The place beside the vehicle belongs to a dismount that was let through already.
	@WrapMethod(method = "dismountVehicle(Lnet/minecraft/world/entity/Entity;)V")
	private void jojo_ripples$setDownBesideVehicle(Entity vehicle, Operation<Void> original) {
		PowerEffectImmunity.runAfterPass((LivingEntity) (Object) this, Kind.DISPLACEMENT, () -> original.call(vehicle));
	}

	@WrapMethod(method = "heal(F)V")
	private void jojo_ripples$guardHeal(float amount, Operation<Void> original) {
		LivingEntity target = (LivingEntity) (Object) this;
		if (PowerAbilityGuards.hasProtectedScope(target)) {
			PowerAbilityGuards.heal(target, () -> original.call(amount));
		}
		else {
			original.call(amount);
		}
	}

	// The one-argument final overload uses this same applicability path.
	@Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardEffect(MobEffectInstance effect, Entity source, CallbackInfoReturnable<Boolean> cir) {
		if (PowerAbilityGuards.denyEffect((LivingEntity) (Object) this, effect, "LivingEntity#addEffect")
				|| OutsideKills.keepsEffect((LivingEntity) (Object) this, effect)) cir.setReturnValue(false);
	}

	@Inject(method = "forceAddEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)V",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardForcedEffect(MobEffectInstance effect, Entity source, CallbackInfo ci) {
		if (PowerAbilityGuards.denyEffect((LivingEntity) (Object) this, effect, "LivingEntity#forceAddEffect")) ci.cancel();
	}

	@Inject(method = "setHealth(F)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardHealth(float health, CallbackInfo ci) {
		if (GuardedWrites.refusesHealth((LivingEntity) (Object) this, health, "LivingEntity#setHealth")
				|| OutsideKills.keepsHealth((LivingEntity) (Object) this, health)) ci.cancel();
	}

	@Inject(method = "kill()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardKill(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((LivingEntity) (Object) this, Kind.VITALS, "LivingEntity#kill")) ci.cancel();
	}

	@Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemove(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((LivingEntity) (Object) this, Kind.VITALS, "Entity#remove")) ci.cancel();
	}

	@Inject(method = "stopUsingItem()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardStopUse(CallbackInfo ci) {
		if (GuardedWrites.refusesStoppedUse((LivingEntity) (Object) this, "LivingEntity#stopUsingItem")) ci.cancel();
	}
}
