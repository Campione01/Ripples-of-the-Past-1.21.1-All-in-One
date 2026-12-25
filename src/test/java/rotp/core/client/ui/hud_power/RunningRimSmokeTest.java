package rotp.core.client.ui.hud_power;

import java.util.List;

/**
 * The gold round the slot of a skill whose time runs (owner 12-24): it gets darker little by little and never in a jump, does
 * not get shorter, is gone with the time, and never lies over a neighbour's icon. Run by SkillBarFramesSmokeTest.
 */
final class RunningRimSmokeTest {
	/** A neighbour's icon begins three columns past its corner, which is a slot's step away. */
	private static final int FIRST_COLUMN = -1;
	private static final int END_COLUMN = SkillSprite.SLOT_STEP + SkillSprite.ICON_OFFSET;
	private static final int TIME_SECONDS = 300;
	/** Of 255 a channel, in a second. */
	private static final int JUMP = 2;
	/** The ink has a little more blue the darker it is, and each channel is rounded by itself: one of 255 of blue, by {@link #light}. */
	private static final int ROUNDING = 1;

	private RunningRimSmokeTest() {}

	static void run() {
		for (boolean chosen : new boolean[] { false, true }) {
			for (RunningRim.Way way : RunningRim.Way.values()) {
				for (boolean pressed : new boolean[] { false, true }) {
					verifyDarkens(way + " chosen=" + chosen, left -> RunningRim.steel(way, left, chosen, pressed));
				}
			}
			verifyDarkens("classic chosen=" + chosen, left -> RunningRim.classic(left, chosen));
		}
		for (RunningRim.Way way : RunningRim.Way.values()) {
			verifyStaysOutOfChosen(way, true);
			verifyStaysOutOfChosen(way, false);
		}
	}

	/** The chosen frame is two pixels thick, and what lies under it is seen in its middle. */
	private static void verifyStaysOutOfChosen(RunningRim.Way way, boolean chosenIsToTheRight) {
		int corner = chosenIsToTheRight ? SkillSprite.SLOT_STEP : -SkillSprite.SLOT_STEP;
		int first = corner + 2;
		int end = corner + SkillSprite.SLOT_SIZE - 2;
		List<RunningRim.Fill> alone = RunningRim.steel(way, 1, false, false);
		List<RunningRim.Fill> beside = RunningRim.steelBesideChosen(way, 1, chosenIsToTheRight);
		String name = way + " beside a chosen slot, to the right=" + chosenIsToTheRight;
		for (RunningRim.Fill fill : beside) {
			boolean inFrameHeight = fill.y1() > 2 && fill.y0() < SkillSprite.SLOT_SIZE - 2;
			require(!inFrameHeight || fill.x1() <= first || fill.x0() >= end, name + " shows inside its frame: " + fill);
		}
		require(beside.size() == alone.size() - 1 && alone.containsAll(beside), name + " loses that column and nothing else");
	}

	private interface Rim {
		List<RunningRim.Fill> at(float left);
	}

	private static void verifyDarkens(String name, Rim rim) {
		List<RunningRim.Fill> first = rim.at(1);
		require(rim.at(2).equals(first), name + ": a clock that lags is the beginning");
		List<RunningRim.Fill> before = first;
		for (int second = TIME_SECONDS; second > 0; second--) {
			List<RunningRim.Fill> fills = rim.at((float) second / TIME_SECONDS);
			require(fills.size() == first.size(), name + " keeps its shape");
			for (int i = 0; i < fills.size(); i++) {
				RunningRim.Fill fill = fills.get(i);
				RunningRim.Fill same = first.get(i);
				require(fill.x0() < fill.x1() && fill.y0() < fill.y1() && fill.x0() >= FIRST_COLUMN && fill.x1() <= END_COLUMN,
						name + " stays off the neighbours' icons: " + fill);
				require(fill.x0() == same.x0() && fill.y0() == same.y0() && fill.x1() == same.x1() && fill.y1() == same.y1(),
						name + " gets no shorter");
				require(fill.color() >>> 24 == 0xFF, name + " is as solid at the end as at the beginning");
				for (int shift = 16; shift >= 0; shift -= 8) {
					int fell = (before.get(i).color() >> shift & 0xFF) - (fill.color() >> shift & 0xFF);
					require(fell <= JUMP, name + " falls by " + fell + " at second " + second);
				}
				require(light(fill.color()) <= light(before.get(i).color()) + ROUNDING, name + " gets brighter at second " + second);
			}
			before = fills;
		}
		require(rim.at(0).isEmpty() && rim.at(-1).isEmpty(), name + " is gone with the time");
		for (int i = 0; i < first.size(); i++) {
			require(light(before.get(i).color()) < light(first.get(i).color()), name + " is darker at the end");
		}
	}

	private static int light(int argb) {
		return (argb >> 16 & 0xFF) * 3 + (argb >> 8 & 0xFF) * 6 + (argb & 0xFF);
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("RunningRimSmokeTest: " + message);
		}
	}
}
