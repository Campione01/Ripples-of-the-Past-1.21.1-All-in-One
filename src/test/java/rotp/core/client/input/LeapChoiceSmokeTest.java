package rotp.core.client.input;

import rotp.core.client.input.LeapChoice.Bar;
import rotp.core.client.input.LeapChoice.JumpLatch;
import rotp.core.client.input.LeapChoice.Pick;

/**
 * Player feedback B9 and B10 (12-15): 1.16 leapt with the open bar's power only (Spin's super jump fired without the
 * Spin bar), and a press held after a ridden leap must not also charge the mount's own jump.
 */
public final class LeapChoiceSmokeTest {
	private LeapChoiceSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		require(LeapChoice.pick(Bar.NONE, true, true) == Pick.NONE, "no bar open still picked a power to leap with");
		require(LeapChoice.pick(Bar.NONE, false, true) == Pick.NONE, "no bar open leapt with the player power");
		require(LeapChoice.pick(Bar.STAND, false, true) == Pick.NONE,
				"the Stand bar fell back to the player power's leap");
		require(LeapChoice.pick(Bar.STAND, true, true) == Pick.STAND, "the Stand bar did not leap with the Stand");
		require(LeapChoice.pick(Bar.PLAYER_POWER, true, true) == Pick.PLAYER_POWER,
				"the player power's bar did not leap with the player power");
		require(LeapChoice.pick(Bar.PLAYER_POWER, true, false) == Pick.NONE,
				"the player power's bar fell back to the Stand's leap");

		require(LeapChoice.triggers(false, true, true), "jump with sneak on foot did not trigger");
		require(!LeapChoice.triggers(false, false, true), "a plain jump on foot triggered a leap");
		require(LeapChoice.triggers(true, false, true), "jump alone while riding did not trigger");
		require(!LeapChoice.triggers(true, true, false) && !LeapChoice.triggers(false, true, false),
				"a leap triggered without the jump key");

		require(LeapChoice.onGround(true, false, false, false, false), "a player on the ground is not on the ground");
		require(LeapChoice.onGround(false, true, false, false, false), "a mount on the ground is not on the ground");
		require(!LeapChoice.onGround(false, false, false, false, false), "nothing on the ground counted as grounded");
		require(!LeapChoice.onGround(true, true, true, false, false), "a Road Roller counted as on the ground");
		require(LeapChoice.onGround(false, false, false, true, true), "a Leaves Glider within a block did not count");
		require(!LeapChoice.onGround(false, false, false, true, false),
				"a Leaves Glider more than a block up counted as on the ground");

		JumpLatch latch = new JumpLatch();
		require(!latch.swallow(true), "a jump before any leap was swallowed");
		latch.onLeap();
		require(latch.swallow(true) && latch.swallow(true), "the jump key held on after a leap was not swallowed");
		require(!latch.swallow(false), "letting go of the jump key was swallowed");
		require(!latch.swallow(true), "the next press after letting go was swallowed");
		latch.onLeap();
		latch.reset();
		require(!latch.swallow(true), "a reset latch still swallowed the jump key");
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
