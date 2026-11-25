package rotp.core.subsystems.mobcontrol;

import java.util.EnumSet;

import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.LookDirective;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/** Runs the LOOK directive in charge while no MOVE directive does (the move goal looks for both). */
final class DirectiveLookGoal extends Goal {
	private final Mob mob;
	private final MobControlState state;

	DirectiveLookGoal(Mob mob, MobControlState state) {
		this.mob = mob;
		this.state = state;
		setFlags(EnumSet.of(Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		return state.winner(ControlSlot.LOOK) != null && state.winner(ControlSlot.MOVE) == null;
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
	public void tick() {
		MobControlState.Request request = state.winner(ControlSlot.LOOK);
		if (request == null) {
			return;
		}
		Vec3 point = ((LookDirective) request.directive()).point();
		if (point != null) {
			mob.getLookControl().setLookAt(point.x, point.y, point.z);
		}
	}
}
