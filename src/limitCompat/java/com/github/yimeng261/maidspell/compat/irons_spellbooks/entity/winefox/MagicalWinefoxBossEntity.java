package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox;

import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.WinefoxBossHealthController.Cause;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import rotp.core.gametest.LimitBreakingGameTests;

/** Test-only shape of the boss: her health lies in a record of its own, which books a hit after the damage events. */
public class MagicalWinefoxBossEntity extends Cow implements Enemy, LimitBreakingGameTests.Shop {
	public static final float MAX = 600;

	public enum State { SEATED, COMBAT, DEFEATED }

	public State state = State.SEATED;
	public float record = MAX;
	Cause cause = Cause.EXTERNAL_UNKNOWN;
	int lastHit = Integer.MIN_VALUE;
	private Player challenger;
	private float taken, byChallenger;
	private boolean phaseTwo, transitioning;
	private final boolean ready;
	/** Whether she refuses to be removed, as the real one always does. */
	public boolean staying;
	/** How often she was shown anew to the players near by. */
	public int resends;

	public MagicalWinefoxBossEntity(Level level) {
		super(EntityType.COW, level);
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(MAX);
		ready = true;
	}

	public void challenge(LivingEntity opponent) {
		state = State.COMBAT;
		challenger = opponent instanceof Player player ? player : null;
		setTarget(opponent);
	}

	/** Whether others did too much of the work for the challenger to be rewarded. */
	public boolean restricted() { return taken <= 0 || (taken - byChallenger) / taken > 0.6F; }

	public boolean isPhaseTwo() { return phaseTwo; }
	public boolean isTransitioning() { return transitioning; }

	/** Her server step: half health opens the scene between the phases, which heals nothing. */
	public void stepPhases() {
		if (state == State.COMBAT && !phaseTwo && !transitioning && record <= MAX / 2) transitioning = true;
	}

	public void finishTransition() {
		transitioning = false;
		phaseTwo = true;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (staying) maidspell$onBlockedRemoval(reason);
		else super.remove(reason);
	}

	public void maidspell$onBlockedRemoval(RemovalReason reason) { resends++; }

	@Override public float getHealth() { return ready ? record : super.getHealth(); }

	@Override
	public void setHealth(float health) {
		if (ready) WinefoxBossHealthController.write(this, health);
		else super.setHealth(health);
	}

	@Override public boolean isAlive() { return !isRemoved(); }
	@Override public boolean isDeadOrDying() { return false; }
	@Override public boolean canBeSeenAsEnemy() { return state == State.COMBAT && super.canBeSeenAsEnemy(); }

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return state != State.COMBAT || transitioning || super.isInvulnerableTo(source);
	}

	@Override public boolean hurt(DamageSource source, float amount) { return hurtGuarded(source, amount); }

	private boolean hurtGuarded(DamageSource source, float amount) {
		if (state == State.DEFEATED) return false;
		if (state == State.SEATED) {
			// A creature's blow starts the fight. A player has to ask for it.
			LivingEntity attacker = mobAttacker(source);
			if (attacker == null) return false;
			challenge(attacker);
		}
		if (WinefoxBossHealthController.wouldBlockHitInterval(this)) return false;
		float before = record;
		WinefoxBossHealthController.withCause(this, Cause.DAMAGE, () -> super.hurt(source, amount));
		taken += before - record;
		if (isChallengerPlayerDamage(source)) byChallenger += before - record;
		if (record <= 0) {
			state = State.DEFEATED;
			setTarget(null);
		}
		return record < before;
	}

	private static LivingEntity mobAttacker(DamageSource source) {
		for (Entity cause : new Entity[] { source.getEntity(), source.getDirectEntity() }) {
			if (cause instanceof LivingEntity living && !(living instanceof Player)) return living;
			if (cause instanceof TraceableEntity shot && shot.getOwner() instanceof LivingEntity owner && !(owner instanceof Player)) return owner;
		}
		return null;
	}

	private boolean isChallengerPlayerDamage(DamageSource source) {
		for (Entity cause : new Entity[] { source.getEntity(), source.getDirectEntity() }) {
			if (cause instanceof Player player && player == challenger) return true;
			if (cause instanceof Projectile shot && shot.getOwner() instanceof Player owner && owner == challenger) return true;
		}
		return false;
	}
}
