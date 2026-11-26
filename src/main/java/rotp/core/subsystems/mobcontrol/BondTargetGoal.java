package rotp.core.subsystems.mobcontrol;

import java.util.EnumSet;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureTraits;
import rotp.core.api.creature.Stance;

import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.phys.AABB;

/**
 * The Defensive and Aggressive stances' choice of a target for a bonded creature that can fight: the most pressing
 * HOSTILE being near (CreatureBonds#threatClass), looked for every {@link #SCAN_INTERVAL} ticks. A target is held at
 * least {@link #HOLD_TICKS} ticks before a more pressing one takes its place. In the Natural and Passive stances it
 * does nothing: the creature's species instincts choose (the owner: no defence without an order).
 */
final class BondTargetGoal extends Goal {
	static final int SCAN_INTERVAL = 20;
	static final int HOLD_TICKS = 60;
	static final double DEFENSIVE_RADIUS = 12.0D;
	static final double AGGRESSIVE_RADIUS = 16.0D;
	private final Mob mob;
	private final MobControlState state;
	@Nullable private LivingEntity chosen;
	private int chosenClass;
	private int chosenAt;
	@Nullable private LivingEntity candidate;
	private int candidateClass;

	BondTargetGoal(Mob mob, MobControlState state) {
		this.mob = mob;
		this.state = state;
		setFlags(EnumSet.of(Flag.TARGET));
	}

	@Override
	public boolean canUse() {
		if ((mob.tickCount + mob.getId()) % SCAN_INTERVAL != 0 || !active()) {
			return false;
		}
		return scan() && (chosen == null || !valid(chosen));
	}

	@Override
	public boolean canContinueToUse() {
		if (!active() || chosen == null || !valid(chosen)) {
			return false;
		}
		if ((mob.tickCount + mob.getId()) % SCAN_INTERVAL == 0 && mob.tickCount - chosenAt >= HOLD_TICKS && scan()
				&& candidate != chosen && candidateClass < chosenClass) {
			choose(candidate, candidateClass);
		}
		return true;
	}

	@Override
	public void start() {
		if (candidate != null) {
			choose(candidate, candidateClass);
		}
	}

	@Override
	public void tick() {
		if (chosen != null && valid(chosen)) {
			if (mob.getTarget() != chosen) {
				mob.setTarget(chosen);
			}
			BrainDirectiveAdapter.holdAttackTarget(mob, state, chosen);
		}
	}

	@Override
	public void stop() {
		if (chosen != null && mob.getTarget() == chosen) {
			mob.setTarget(null);
		}
		BrainDirectiveAdapter.releaseAttackTarget(mob, chosen);
		chosen = null;
		candidate = null;
	}

	private void choose(LivingEntity target, int threatClass) {
		chosen = target;
		chosenClass = threatClass;
		chosenAt = mob.tickCount;
		mob.setTarget(target);
	}

	private boolean active() {
		Bond bond = CreatureBonds.bondOf(mob);
		if (bond == null || ControlledMobBehaviorLeases.isPeaceful(mob)) {
			return false;
		}
		Stance stance = CreatureBonds.stanceOf(mob);
		return (stance == Stance.DEFENSIVE || stance == Stance.AGGRESSIVE)
				&& CreatureTraits.hasAny(state.traits(), CreatureTraits.CAN_ATTACK | CreatureTraits.HAS_STAND);
	}

	private boolean valid(LivingEntity target) {
		Bond bond = CreatureBonds.bondOf(mob);
		return bond != null && target.isAlive() && !target.isRemoved() && target.level() == mob.level()
				&& EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)
				&& mob.distanceToSqr(target) <= radius() * radius() * 4.0D
				&& CreatureBonds.threatClass(bond, mob, target) >= 0;
	}

	// its bond's (a Requiem lifeform defends wider), never narrower than the Aggressive stance's
	private double radius() {
		Bond bond = CreatureBonds.bondOf(mob);
		double defence = bond != null ? bond.defenceRadius() : DEFENSIVE_RADIUS;
		return CreatureBonds.stanceOf(mob) == Stance.AGGRESSIVE ? Math.max(AGGRESSIVE_RADIUS, defence) : defence;
	}

	// the most pressing threat in reach, into candidate
	private boolean scan() {
		Bond bond = CreatureBonds.bondOf(mob);
		candidate = null;
		candidateClass = Integer.MAX_VALUE;
		if (bond == null) {
			return false;
		}
		double radius = radius();
		TargetingConditions conditions = TargetingConditions.forCombat().range(radius);
		AABB area = mob.getBoundingBox().inflate(radius, radius / 2.0D, radius);
		List<LivingEntity> near = mob.level().getEntitiesOfClass(LivingEntity.class, area,
				other -> other != mob && other.isAlive() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(other));
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity other : near) {
			int threatClass = CreatureBonds.threatClass(bond, mob, other);
			if (threatClass < 0 || threatClass > candidateClass || !conditions.test(mob, other)) {
				continue;
			}
			double distance = mob.distanceToSqr(other);
			if (threatClass < candidateClass || distance < bestDistance) {
				candidate = other;
				candidateClass = threatClass;
				bestDistance = distance;
			}
		}
		return candidate != null;
	}
}
