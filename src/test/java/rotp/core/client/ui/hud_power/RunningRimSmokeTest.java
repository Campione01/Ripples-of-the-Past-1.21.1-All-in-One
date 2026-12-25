package rotp.core.client.ui.hud_power;

import java.util.List;

/**
 * The gold round the slot of a skill whose time runs (owner 12-24): it gets darker in five steps of the same length, each to
 * be told from the one before, is there to the last tick and gone after it, does not get shorter, and never lies over a
 * neighbour's icon. Run by SkillBarFramesSmokeTest.
 */
final class RunningRimSmokeTest {
	/** A neighbour's icon begins three columns past its corner, which is a slot's step away. */
	private static final int FIRST_COLUMN = -1;
	private static final int END_COLUMN = SkillSprite.SLOT_STEP + SkillSprite.ICON_OFFSET;
	private static final int TIME_TICKS = 6000;

	private RunningRimSmokeTest() {}

	static void run() {
		int before = RunningRim.STEPS;
		int[] ticksOfStep = new int[RunningRim.STEPS + 1];
		for (int left = TIME_TICKS; left > 0; left--) {
			int step = RunningRim.step((float) left / TIME_TICKS);
			require(step >= 1 && step <= before, "it never gets brighter, and is there while a tick is left: " + left);
			ticksOfStep[step]++;
			before = step;
		}
		for (int step = 1; step <= RunningRim.STEPS; step++) {
			require(ticksOfStep[step] == TIME_TICKS / RunningRim.STEPS, "step " + step + " is as long as the others");
		}
		require(RunningRim.step(0) == 0 && RunningRim.step(-1) == 0, "nothing runs, nothing shows");
		require(RunningRim.step(1) == RunningRim.STEPS && RunningRim.step(2) == RunningRim.STEPS, "a clock that lags is the beginning");

		for (boolean chosen : new boolean[] { false, true }) {
			for (RunningRim.Way way : RunningRim.Way.values()) {
				for (boolean pressed : new boolean[] { false, true }) {
					verifySteps(way + " chosen=" + chosen, step -> RunningRim.steel(way, step, chosen, pressed));
				}
			}
			verifySteps("classic chosen=" + chosen, step -> RunningRim.classic(step, chosen));
		}
	}

	private interface Rim {
		List<RunningRim.Fill> at(int step);
	}

	private static void verifySteps(String name, Rim rim) {
		List<RunningRim.Fill> darker = rim.at(1);
		for (int step = 1; step <= RunningRim.STEPS; step++) {
			List<RunningRim.Fill> fills = rim.at(step);
			require(fills.size() == darker.size(), name + " keeps its shape");
			for (int i = 0; i < fills.size(); i++) {
				RunningRim.Fill fill = fills.get(i);
				RunningRim.Fill under = darker.get(i);
				require(fill.x0() < fill.x1() && fill.y0() < fill.y1() && fill.x0() >= FIRST_COLUMN && fill.x1() <= END_COLUMN,
						name + " stays off the neighbours' icons: " + fill);
				require(fill.x0() == under.x0() && fill.y0() == under.y0() && fill.x1() == under.x1() && fill.y1() == under.y1(),
						name + " gets no shorter");
				require(step == 1 || light(fill.color()) > light(under.color()), name + " is darker at step " + (step - 1));
			}
			darker = fills;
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
