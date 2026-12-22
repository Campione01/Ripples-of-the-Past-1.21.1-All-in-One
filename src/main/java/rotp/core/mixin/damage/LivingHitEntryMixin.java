package rotp.core.mixin.damage;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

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
	/** The living attackers of the last while and the tick count of this creature at their last accepted blow. */
	@Unique private Map<UUID, Integer> jojo_ripples$struckBy = Collections.emptyMap();

	// A caller may have gone straight to hurt. Reuse a caller's window for the same source.
	// The separate HEAD marker still observes the source passed through other hurt wrappers.
	@WrapMethod(method = "hurt")
	private boolean jojo_ripples$standHitWindow(DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.takeHit(source, () -> original.call(source, amount));
	}

	@Inject(method = "hurt", at = @At("HEAD"), order = 100)
	private void jojo_ripples$enteredHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		LimitBreakingHits.enteredLiving(source);
	}

	@Inject(method = "hurt", at = @At("RETURN"))
	private void jojo_ripples$recordHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		if ((Object) this instanceof Mob mob && ci.getReturnValueZ() && mob.isAlive()) {
			jojo_ripples$inScene = LimitBreakingHits.inLastScene(mob);
			if (source.getEntity() instanceof LivingEntity) {
				if (jojo_ripples$struckBy.isEmpty()) jojo_ripples$struckBy = new HashMap<>();
				jojo_ripples$struckBy.values().removeIf(tick -> !jojo_ripples$lately(tick));
				jojo_ripples$struckBy.put(LimitBreakingHits.attackerId(source), mob.tickCount);
			}
		}
	}

	@Unique
	private boolean jojo_ripples$lately(int tick) {
		return ((LivingEntity) (Object) this).tickCount - tick <= FIGHT_TICKS;
	}

	@Override
	public boolean jojo_ripples$struckLatelyBy(UUID attacker) {
		Integer tick = jojo_ripples$struckBy.get(attacker);
		return tick != null && jojo_ripples$lately(tick);
	}

	@Override
	public boolean jojo_ripples$fighting() {
		Mob mob = (Mob) (Object) this;
		// A dormant boss can still have a live targeting goal before its encounter starts.
		return !jojo_ripples$inScene && !((LimitBreakingHits.CombatHistory) this).jojo_ripples$changingPhase()
				&& mob.canBeSeenAsEnemy() && (mob.getTarget() != null
				|| jojo_ripples$struckBy.values().stream().anyMatch(tick -> jojo_ripples$lately(tick))
				|| mob instanceof WitherBoss wither && wither.getInvulnerableTicks() > 0);
	}
}
