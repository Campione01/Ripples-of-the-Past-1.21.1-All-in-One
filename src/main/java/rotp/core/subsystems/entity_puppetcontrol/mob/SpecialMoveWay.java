package rotp.core.subsystems.entity_puppetcontrol.mob;

import javax.annotation.Nullable;

import rotp.core.api.control.CreatureSpecialMove;
import rotp.core.api.control.CreatureSpecialMove.Step;

import net.minecraft.world.phys.HitResult;

/** A move only its kind has. */
final class SpecialMoveWay implements RightButtonWay {
	private final SteeredMob steered;
	private final CreatureSpecialMove move;
	private final MobButtons buttons;
	private int madeTicks;
	private boolean over;

	SpecialMoveWay(SteeredMob steered, CreatureSpecialMove move, MobButtons buttons) {
		this.steered = steered;
		this.move = move;
		this.buttons = buttons;
	}

	@Override
	public boolean press(@Nullable HitResult aimed) {
		madeTicks = 0;
		over = false;
		step();
		return true;
	}

	@Override
	public void hold(int heldTicks) {
		step();
	}

	private void step() {
		if (over || buttons.restsRight()) {
			return;
		}
		Step step = move.hold(steered.mob(), steered.guide(), madeTicks++);
		over = step != Step.GOES_ON;
		if (step == Step.DONE) {
			buttons.restAfterRight(move.restTicks(steered.mob()));
		}
	}

	@Override
	public void release(boolean acts) {
		move.release(steered.mob(), steered.guide());
	}
}
