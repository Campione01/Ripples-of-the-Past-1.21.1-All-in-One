package rotp.core.mixin.damage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import rotp.core.api.damage.LimitBreakingHits;

/** Per-creature, transient combat history. A rising health bar alone cannot finish a rebirth. */
@Mixin(value = LivingEntity.class, priority = 100)
abstract class LivingHitEntryMixin implements LimitBreakingHits.CombatHistory {
	@Unique private boolean jojo_ripples$inScene;
	@Unique private int jojo_ripples$lastLivingHit = -201;

	// A caller may have gone straight to hurt. Reuse a caller's window for the same source.
	// The separate HEAD marker still observes the source passed through other hurt wrappers.
	@WrapMethod(method = "hurt")
	private boolean jojo_ripples$standHitWindow(DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.withStandVisibility(source, () -> original.call(source, amount));
	}

	@Inject(method = "hurt", at = @At("HEAD"), order = 100)
	private void jojo_ripples$enteredHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		LimitBreakingHits.enteredLiving(source);
	}

	@Inject(method = "hurt", at = @At("RETURN"))
	private void jojo_ripples$recordHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		if ((Object) this instanceof Mob mob && ci.getReturnValueZ() && mob.isAlive()) {
			jojo_ripples$inScene = mob.getHealth() <= 1;
			if (source.getEntity() instanceof LivingEntity) jojo_ripples$lastLivingHit = mob.tickCount;
		}
	}

	@Override
	public boolean jojo_ripples$fighting() {
		Mob mob = (Mob) (Object) this;
		// A dormant boss can still have a live targeting goal before its encounter starts.
		return !jojo_ripples$inScene && !((LimitBreakingHits.CombatHistory) this).jojo_ripples$changingPhase()
				&& mob.canBeSeenAsEnemy() && (mob.getTarget() != null
				|| mob.tickCount - jojo_ripples$lastLivingHit <= 200
				|| mob instanceof WitherBoss wither && wither.getInvulnerableTicks() > 0);
	}
}
