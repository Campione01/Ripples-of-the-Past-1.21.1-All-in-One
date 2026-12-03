package rotp.core.client.ui.hud_power;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.LeapIconMode;

/**
 * When the leap icon shows: by default from a leap until it is recharged and possible again, fading in after the leap
 * and out once full; the "always" mode draws it as 1.16 did, the "never" mode not at all. The picture itself can only
 * be seen in the game.
 */
public final class LeapIconVisibilitySmokeTest {
	private static final LeapIconMode DEFAULT = LeapIconMode.WHILE_RECHARGING;
	private static final long FRAME = 16;

	private LeapIconVisibilitySmokeTest() {}

	public static void main(String[] args) {
		check(new ClientModSettings.Settings().leapIcon == DEFAULT,
				"the default mode shows the icon only while recharging");

		// never hidden while recharging
		for (float fill : new float[] { 0, 0.25F, 0.99F }) {
			check(LeapIconVisibility.wanted(DEFAULT, fill, false), "a leap filled " + fill + " is still recharging: shown");
			check(LeapIconVisibility.alpha(DEFAULT, fill, false, 0, FRAME) > 0,
					"right after a leap (filled " + fill + ") the icon starts to show");
			check(LeapIconVisibility.alpha(DEFAULT, fill, false, 1, FRAME) == 1, "while recharging a shown icon stays whole");
		}
		check(LeapIconVisibility.alpha(DEFAULT, 0, false, 0, LeapIconVisibility.FADE_MILLIS) == 1,
				"after a leap the icon has faded in within the fade time");
		check(LeapIconVisibility.alpha(DEFAULT, 0, false, 0, LeapIconVisibility.FADE_MILLIS / 2) < 1,
				"after a leap the icon fades in, not at once");

		// a leap that outlasts its recharge: shown until the landing
		check(LeapIconVisibility.afterLeap(0, true, 1), "the moment of the key the icon is wanted, before the cooldown comes");
		check(LeapIconVisibility.afterLeap(2000, false, 1), "still in the air (no leap possible) the icon stays");
		check(LeapIconVisibility.afterLeap(2000, true, 0.5F), "landed but recharging the icon stays");
		check(!LeapIconVisibility.afterLeap(2000, true, 1), "landed and recharged the leap is over");
		check(!LeapIconVisibility.afterLeap(-1, false, 1), "without a leap a fall or a jump shows nothing");
		check(LeapIconVisibility.wanted(DEFAULT, 1, true), "a recharged leap still in the air is shown");

		// hidden when full and idle, after a short fade
		check(!LeapIconVisibility.wanted(DEFAULT, 1, false), "a recharged leap is not shown");
		float fading = LeapIconVisibility.alpha(DEFAULT, 1, false, 1, FRAME);
		check(fading > 0 && fading < 1, "once full the icon fades out, not at once: " + fading);
		check(LeapIconVisibility.alpha(DEFAULT, 1, false, 1, LeapIconVisibility.FADE_MILLIS) == 0,
				"once full the icon is gone within the fade time");
		check(LeapIconVisibility.alpha(DEFAULT, 1, false, 0, FRAME) == 0, "full and idle the icon stays hidden");
		check(LeapIconVisibility.FADE_MILLIS == 500, "a fade takes about 10 ticks");

		// the 1.16 behaviour and the off switch
		for (float fill : new float[] { 0, 0.5F, 1 }) {
			check(LeapIconVisibility.wanted(LeapIconMode.ALWAYS, fill, false), "always: shown at fill " + fill);
			check(LeapIconVisibility.alpha(LeapIconMode.ALWAYS, fill, false, 0, 0) == 1,
					"always: drawn whole at once, as 1.16, at fill " + fill);
			check(!LeapIconVisibility.wanted(LeapIconMode.NEVER, fill, true), "never: hidden at fill " + fill);
			check(LeapIconVisibility.alpha(LeapIconMode.NEVER, fill, true, 1, 0) == 0, "never: gone at once at fill " + fill);
		}
		check(LeapIconVisibility.alpha(DEFAULT, 0.5F, false, 0.4F, -50) == 0.4F, "a clock that runs back changes nothing");
		System.out.println("LeapIconVisibilitySmokeTest: passed");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
