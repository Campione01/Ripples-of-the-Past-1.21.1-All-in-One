package rotp.core.subsystems.mobcontrol;

import java.util.EnumSet;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.Directive;
import rotp.core.api.creature.LookDirective;
import rotp.core.api.creature.MoveDirective;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Runs the MOVE directive in charge: holds the MOVE and LOOK flags at priority -1, so the mob's strolls, panic, tempt,
 * avoid and look-around goals wait while it lives, and asks the navigation for a path every {@link #REPATH_INTERVAL}
 * ticks at most.
 */
final class DirectiveMoveGoal extends Goal {
	static final int REPATH_INTERVAL = 10;
	private final Mob mob;
	private final MobControlState state;
	@Nullable private MobControlState.Request current;
	@Nullable private Directive currentDirective;
	private int repathIn;
	private boolean moving;

	DirectiveMoveGoal(Mob mob, MobControlState state) {
		this.mob = mob;
		this.state = state;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		MobControlState.Request request = state.winner(ControlSlot.MOVE);
		return request != null && !yieldsToFight(request);
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		current = null;
		currentDirective = null;
		moving = false;
	}

	@Override
	public void stop() {
		current = null;
		currentDirective = null;
		moving = false;
		mob.getNavigation().stop();
	}

	@Override
	public void tick() {
		MobControlState.Request request = state.winner(ControlSlot.MOVE);
		if (request == null) {
			return;
		}
		if (request != current || request.directive() != currentDirective) {
			current = request;
			currentDirective = request.directive();
			repathIn = 0;
		}
		MoveDirective move = (MoveDirective) request.directive();
		Vec3 anchor = move.anchor();
		Entity followed = move.entity();
		if (anchor == null || followed != null && followed.level() != mob.level()) {
			holdStill();
			look(null);
			return;
		}
		double distanceSqr = mob.distanceToSqr(anchor);
		double near = move.near();
		double far = move.far();
		boolean wantsToMove = moving ? distanceSqr > near * near : distanceSqr > far * far;
		if (!wantsToMove) {
			holdStill();
		}
		else {
			moving = true;
			if (--repathIn <= 0) {
				repathIn = REPATH_INTERVAL;
				boolean found = followed != null
						? mob.getNavigation().moveTo(followed, move.speed())
						: mob.getNavigation().moveTo(anchor.x, anchor.y, anchor.z, move.speed());
				request.repaths++;
				Path path = mob.getNavigation().getPath();
				if (found && path != null && path.canReach()) {
					request.failedPaths = 0;
				}
				else {
					request.failedPaths++;
				}
			}
		}
		look(followed);
	}

	private void holdStill() {
		if (moving) {
			moving = false;
			mob.getNavigation().stop();
		}
	}

	private void look(@Nullable Entity followed) {
		MobControlState.Request lookRequest = state.winner(ControlSlot.LOOK);
		if (lookRequest != null) {
			Vec3 point = ((LookDirective) lookRequest.directive()).point();
			if (point != null) {
				mob.getLookControl().setLookAt(point.x, point.y, point.z);
				return;
			}
		}
		if (!moving && followed != null) {
			mob.getLookControl().setLookAt(followed, 10.0F, (float) mob.getMaxHeadXRot());
		}
	}

	// leaves the post to the mob's own fighting goals while its target is within the directive's engage radius
	private boolean yieldsToFight(MobControlState.Request request) {
		MoveDirective move = (MoveDirective) request.directive();
		double radius = move.engageRadius();
		if (radius <= 0.0D) {
			return false;
		}
		LivingEntity target = mob.getTarget();
		Vec3 anchor = move.anchor();
		return target != null && target.isAlive() && anchor != null && target.level() == mob.level()
				&& target.distanceToSqr(anchor) <= radius * radius;
	}
}
