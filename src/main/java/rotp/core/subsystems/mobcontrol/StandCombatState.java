package rotp.core.subsystems.mobcontrol;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlHandle;

/** StandCombatControl's hold on one mob: engaged or not, since when, and its STAND_COMBAT requests. */
final class StandCombatState {
	boolean engaged;
	int lastSwitch = Integer.MIN_VALUE;
	int lastCall = Integer.MIN_VALUE;
	@Nullable ControlHandle approach;
	@Nullable ControlHandle look;
	@Nullable ControlHandle retreat;

	void releaseApproach() {
		if (approach != null) {
			approach.release();
			approach = null;
		}
		if (look != null) {
			look.release();
			look = null;
		}
	}

	void releaseRetreat() {
		if (retreat != null) {
			retreat.release();
			retreat = null;
		}
	}

	void releaseAll() {
		releaseApproach();
		releaseRetreat();
	}
}
