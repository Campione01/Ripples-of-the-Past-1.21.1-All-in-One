package rotp.core.subsystems.mobcontrol;

import java.util.EnumSet;

import javax.annotation.Nullable;

import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.TargetDirective;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Holds the TARGET directive in charge as the mob's target, at priority -1 of its target selector, so none of its own
 * target goals replaces it while it lives. A Heaven's Door peaceful lease outranks it: then it does not run at all.
 */
final class DirectiveTargetGoal extends Goal {
	private final Mob mob;
	private final MobControlState state;
	@Nullable private LivingEntity held;

	DirectiveTargetGoal(Mob mob, MobControlState state) {
		this.mob = mob;
		this.state = state;
		setFlags(EnumSet.of(Flag.TARGET));
	}

	@Override
	public boolean canUse() {
		return directedTarget() != null;
	}

	@Override
	public boolean canContinueToUse() {
		return directedTarget() != null;
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		hold();
	}

	@Override
	public void tick() {
		hold();
	}

	@Override
	public void stop() {
		if (held != null && mob.getTarget() == held) {
			mob.setTarget(null);
		}
		held = null;
	}

	private void hold() {
		LivingEntity target = directedTarget();
		if (target == null) {
			return;
		}
		if (held != null && held != target && mob.getTarget() == held) {
			mob.setTarget(null);
		}
		held = target;
		if (mob.getTarget() != target) {
			mob.setTarget(target);
		}
	}

	@Nullable
	private LivingEntity directedTarget() {
		if (ControlledMobBehaviorLeases.isPeaceful(mob)) {
			return null;
		}
		MobControlState.Request request = state.winner(ControlSlot.TARGET);
		if (request == null) {
			return null;
		}
		LivingEntity target = ((TargetDirective) request.directive()).target();
		return target != null && target.level() == mob.level() && mob.canAttack(target) ? target : null;
	}
}
