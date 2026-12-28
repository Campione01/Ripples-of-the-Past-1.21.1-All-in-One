package rotp.core.client.input.controlscheme;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * The mouse press that opens the ability selection wheel ends there. Vanilla's MouseHandler hands a press to the screen
 * that is open once the press's event is done, so the wheel a switch key on a mouse button had just opened took that same
 * press as a click on the sector under the pointer (setScreen puts the pointer at the window's middle, which at some window
 * sizes lands a fraction of a pixel off the wheel's centre, and a wheel placed off the middle ignores the pointer and takes
 * its current slot), picked it and closed at once. In both looks. Kept free of client classes so a test can check it.
 */
public final class WheelPressRules {
	private WheelPressRules() {}

	/** Whether this mouse event is the press that opened the wheel: no wheel before the core handled it, a wheel after. */
	public static boolean endsOpeningPress(int action, boolean wheelBefore, boolean wheelAfter) {
		return action == InputConstants.PRESS && !wheelBefore && wheelAfter;
	}
}
