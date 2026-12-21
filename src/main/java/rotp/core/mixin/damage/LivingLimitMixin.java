package rotp.core.mixin.damage;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.damage.LimitBreakingHits;

@Mixin(value = LivingEntity.class, priority = 1100)
abstract class LivingLimitMixin implements LimitBreakingHits.BaseDamage {
	// The special caller has to be LivingEntity itself. Its own virtual calls (actuallyHurt,
	// die and the loot hooks) still dispatch to the creature, including other mods' mixins.
	@Unique private static final MethodHandle jojo_ripples$hurtBase = jojo_ripples$base("hurt", float.class);
	@Unique private static final MethodHandle jojo_ripples$invulnerableBase = jojo_ripples$base("isInvulnerableTo");

	@Unique
	private static MethodHandle jojo_ripples$base(String name, Class<?>... rest) {
		try {
			return MethodHandles.lookup().findSpecial(LivingEntity.class, name,
					MethodType.methodType(boolean.class, DamageSource.class, rest), LivingEntity.class);
		}
		catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	@Override
	public boolean jojo_ripples$baseHurt(DamageSource source, float amount) {
		try {
			return (boolean) jojo_ripples$hurtBase.invokeExact((LivingEntity) (Object) this, source, amount);
		}
		catch (RuntimeException | Error e) { throw e; }
		catch (Throwable e) { throw new IllegalStateException(e); }
	}

	@Override
	public boolean jojo_ripples$baseInvulnerable(DamageSource source) {
		try {
			return (boolean) jojo_ripples$invulnerableBase.invokeExact((LivingEntity) (Object) this, source);
		}
		catch (RuntimeException | Error e) { throw e; }
		catch (Throwable e) { throw new IllegalStateException(e); }
	}

	@Inject(method = "hurt", at = @At("HEAD"))
	private void jojo_ripples$enteredHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		LimitBreakingHits.enteredLiving(source);
	}

	@WrapMethod(method = "isInvulnerableTo")
	private boolean jojo_ripples$maskBase(DamageSource source, Operation<Boolean> original) {
		return LimitBreakingHits.baseCheck(source, () -> original.call(source));
	}

	@WrapOperation(method = {"hurt", "actuallyHurt"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;isInvulnerableTo(Lnet/minecraft/world/damagesource/DamageSource;)Z"), require = 2)
	private boolean jojo_ripples$baseRules(LivingEntity entity, DamageSource source, Operation<Boolean> original) {
		return LimitBreakingHits.active(entity, source) ? ((LimitBreakingHits.BaseDamage) entity).jojo_ripples$baseInvulnerable(source)
				: original.call(entity, source);
	}
}
