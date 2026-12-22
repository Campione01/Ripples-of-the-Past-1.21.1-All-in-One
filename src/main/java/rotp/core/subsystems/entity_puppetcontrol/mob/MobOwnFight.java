package rotp.core.subsystems.entity_puppetcontrol.mob;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.MobInvoker;
import rotp.core.subsystems.entity_puppetcontrol.BodyCrosshair;
import rotp.core.subsystems.entity_puppetcontrol.SteeredHarm;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

/**
 * A creature fights as its species does by itself, with its goals or its brain, against the being in its guide's crosshair
 * and as long as the button is held: a blaze sets itself alight and shoots, a guardian burns, an evoker casts. Its legs, its
 * look and its choice of an enemy stay with the guide.
 */
final class MobOwnFight implements RightButtonWay {
	private static final double SIGHT_BLOCKS = 64.0D;
	private static final float AIM_MARGIN_BLOCKS = 0.3F;
	/** Whom it already fights it keeps while its guide does not look further away from them than this. */
	private static final double KEEPS_WITHIN_COSINE = Math.cos(Math.toRadians(30.0D));
	/** By itself, a creature that is through with an enemy takes about as long to find them again. */
	private static final int NEXT_ROUND_TICKS = 10;
	private static final int REST_TICKS = 40;

	private final SteeredMob steered;
	private final Mob mob;
	private final MobButtons buttons;
	private final boolean usesBrain;
	@Nullable private LivingEntity enemy;
	@Nullable private GoalSelector goals;
	private int nextRoundTicks;
	private boolean fought;

	MobOwnFight(SteeredMob steered, MobButtons buttons) {
		this.steered = steered;
		this.mob = steered.mob();
		this.buttons = buttons;
		// a piglin's brain would rather barter away what it holds
		this.usesBrain = !(mob instanceof AbstractPiglin)
				&& mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED);
	}

	/** Whether it does something against somebody right now. */
	boolean isFighting() {
		return enemy != null && (usesBrain || goals != null && isAnyRunning(goals));
	}

	boolean isFightingByBrain() {
		return enemy != null && usesBrain;
	}

	@Override
	public boolean press(@Nullable HitResult aimed) {
		fought = false;
		return true;
	}

	@Override
	public void hold(int heldTicks) {
		if (buttons.restsRight()) {
			return;
		}
		LivingEntity wanted = whomToFight();
		if (wanted != enemy) {
			stop();
			enemy = wanted;
		}
		if (enemy == null) {
			return;
		}
		if (usesBrain) {
			mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, enemy);
			fought = true;
		}
		else {
			fightByGoals();
		}
	}

	@Override
	public void release(boolean acts) {
		stop();
		if (fought) {
			buttons.restAfterRight(REST_TICKS);
		}
	}

	@Nullable
	private LivingEntity whomToFight() {
		LivingEntity ahead = BodyCrosshair.beingIn(steered.crosshair()
				.pick(SIGHT_BLOCKS, AIM_MARGIN_BLOCKS, ClipContext.Block.COLLIDER));
		LivingEntity wanted = ahead != null ? ahead : enemy != null && isStillAhead(enemy) ? enemy : null;
		return wanted != null && SteeredHarm.mayHarm(steered.guide(), wanted) ? wanted : null;
	}

	private boolean isStillAhead(LivingEntity being) {
		return being.isAlive() && being.level() == mob.level() && steered.crosshair().canBeAimedAt(being)
				&& being.distanceToSqr(mob) <= SIGHT_BLOCKS * SIGHT_BLOCKS
				&& being.getEyePosition().subtract(mob.getEyePosition()).normalize().dot(steered.crosshair().look())
						>= KEEPS_WITHIN_COSINE
				&& mob.getSensing().hasLineOfSight(being);
	}

	// ---- with goals

	private void fightByGoals() {
		if (nextRoundTicks > 0) {
			nextRoundTicks--;
			return;
		}
		MobInvoker will = (MobInvoker) mob;
		if (goals == null) {
			goals = whatItFightsWith();
			will.setTargetQuietly(enemy);
		}
		else if (mob.getTarget() == null) {
			// a goal is through with them; without this pause a guardian would burn on for good
			stopGoals();
			nextRoundTicks = NEXT_ROUND_TICKS;
			return;
		}
		goals.tick();
		fought |= isAnyRunning(goals);
	}

	/** Its blow is on the other button and its weapon has a way of its own. */
	private GoalSelector whatItFightsWith() {
		GoalSelector fight = new GoalSelector(mob.level().getProfilerSupplier());
		for (WrappedGoal own : List.copyOf(mob.goalSelector.getAvailableGoals())) {
			if (!(own.getGoal() instanceof MeleeAttackGoal)) {
				fight.addGoal(own.getPriority(), new OnlyAgainstSomebody(mob, own.getGoal()));
			}
		}
		return fight;
	}

	private static boolean isAnyRunning(GoalSelector goals) {
		return goals.getAvailableGoals().stream().anyMatch(WrappedGoal::isRunning);
	}

	/** Leaves out what the creature would also do with nobody to fight: strolling, grazing, looking about. */
	private static final class OnlyAgainstSomebody extends Goal {
		private final Mob mob;
		private final Goal goal;

		OnlyAgainstSomebody(Mob mob, Goal goal) {
			this.mob = mob;
			this.goal = goal;
			setFlags(goal.getFlags());
		}

		@Override
		public boolean canUse() {
			LivingEntity enemy = mob.getTarget();
			if (enemy == null) {
				return false;
			}
			MobInvoker will = (MobInvoker) mob;
			will.setTargetQuietly(null);
			boolean needsNobody;
			try {
				needsNobody = goal.canUse();
			}
			finally {
				will.setTargetQuietly(enemy);
			}
			return !needsNobody && goal.canUse();
		}

		@Override
		public boolean canContinueToUse() {
			return goal.canContinueToUse();
		}

		@Override
		public boolean isInterruptable() {
			return goal.isInterruptable();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return goal.requiresUpdateEveryTick();
		}

		@Override
		public void start() {
			goal.start();
		}

		@Override
		public void tick() {
			goal.tick();
		}

		@Override
		public void stop() {
			goal.stop();
		}
	}

	// ----

	private void stopGoals() {
		if (goals != null) {
			goals.getAvailableGoals().stream().filter(WrappedGoal::isRunning).forEach(WrappedGoal::stop);
			goals = null;
		}
	}

	private void stop() {
		stopGoals();
		if (enemy != null) {
			if (usesBrain) {
				stopBrain();
			}
			((MobInvoker) mob).setTargetQuietly(null);
			mob.setAggressive(false);
		}
		enemy = null;
		nextRoundTicks = 0;
	}

	private void stopBrain() {
		Brain<?> brain = mob.getBrain();
		SteeredMob.stopBrain(brain, (ServerLevel) mob.level(), mob);
		brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
		brain.eraseMemory(MemoryModuleType.ATTACK_COOLING_DOWN);
		brain.eraseMemory(MemoryModuleType.WALK_TARGET);
		brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
	}
}
