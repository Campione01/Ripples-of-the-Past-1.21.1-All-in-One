package rotp.core.client.ui.hud_power;

import rotp.core.config.client.LeapIconMode;

/**
 * When the leap icon beside the hotbar shows, by the client setting. No leap charges up before it goes (a leap is
 * sneak and jump at once), so in the default mode the icon shows from a leap until it is recharged and the user can
 * leap again: a long leap can outlast the recharge, and the icon stays (dim) until the landing.
 */
public final class LeapIconVisibility {
	/** A whole fade in or out: about 10 ticks. */
	public static final long FADE_MILLIS = 500;
	/** Right after the key the user is still on the ground and the cooldown not yet back from the server. */
	public static final long LEAP_GRACE_MILLIS = 500;

	private LeapIconVisibility() {}

	/**
	 * Whether the user is still in a leap: from the key ({@code sinceLeapMillis} ago, negative when there was none) until
	 * the leap is recharged ({@code fill} 1) and possible again.
	 */
	public static boolean afterLeap(long sinceLeapMillis, boolean leapPossible, float fill) {
		if (sinceLeapMillis < 0) {
			return false;
		}
		return sinceLeapMillis < LEAP_GRACE_MILLIS || !(leapPossible && fill >= 1);
	}

	/** Whether the icon should be on the HUD for a leap filled this far (1: recharged). */
	public static boolean wanted(LeapIconMode mode, float fill, boolean afterLeap) {
		return switch (mode) {
			case ALWAYS -> true;
			case NEVER -> false;
			case WHILE_RECHARGING -> fill < 1 || afterLeap;
		};
	}

	/**
	 * The icon's opacity {@code elapsedMillis} after it was {@code alpha}: in the default mode it fades toward shown or
	 * hidden, a whole fade in {@link #FADE_MILLIS}; the other modes show it or hide it at once, so "always" draws as 1.16.
	 */
	public static float alpha(LeapIconMode mode, float fill, boolean afterLeap, float alpha, long elapsedMillis) {
		if (mode != LeapIconMode.WHILE_RECHARGING) {
			return wanted(mode, fill, afterLeap) ? 1 : 0;
		}
		float step = Math.max(0, elapsedMillis) / (float) FADE_MILLIS;
		return wanted(mode, fill, afterLeap) ? Math.min(1, alpha + step) : Math.max(0, alpha - step);
	}
}
