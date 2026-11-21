package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.List;

/**
 * How a slot shows a temporal suspension (R773 TS-SUSPEND), from the server's snapshot: the opener filling a locked
 * Temporary Cancel from the bottom, and the hold of a suspension as a border that drains clockwise from the top middle.
 * No client types, so that a server game test can ask it.
 */
public final class TemporalSlotProgress {
	private TemporalSlotProgress() {}

	/** How much of the opener has played, 0 to 1; a missing total counts as played. */
	public static float openerShare(float elapsedTicks, int totalTicks) {
		return totalTicks <= 0 ? 1.0F : clamp(elapsedTicks / totalTicks);
	}

	/** How much of the hold is left, 0 to 1; a missing total counts as gone. */
	public static float holdShare(float remainingTicks, int totalTicks) {
		return totalTicks <= 0 ? 0.0F : clamp(remainingTicks / totalTicks);
	}

	/**
	 * The border still standing around a square slot, as rectangles {x0, y0, x1, y1}: the whole border at 1, starting at the
	 * top middle and going clockwise, so that as the hold runs out its end draws back towards the top middle.
	 */
	public static List<int[]> drainBorder(float share, int left, int top, int size, int thickness) {
		List<int[]> parts = new ArrayList<>();
		int half = size / 2;
		int length = Math.round(clamp(share) * 4 * size);
		int right = left + size;
		int bottom = top + size;
		int middle = left + half;
		// top, middle to the right
		int run = Math.min(length, size - half);
		if (run > 0) {
			parts.add(new int[] { middle, top, middle + run, top + thickness });
		}
		length -= run;
		run = Math.min(length, size);
		if (run > 0) {
			parts.add(new int[] { right - thickness, top, right, top + run });
		}
		length -= run;
		run = Math.min(length, size);
		if (run > 0) {
			parts.add(new int[] { right - run, bottom - thickness, right, bottom });
		}
		length -= run;
		run = Math.min(length, size);
		if (run > 0) {
			parts.add(new int[] { left, bottom - run, left + thickness, bottom });
		}
		length -= run;
		run = Math.min(length, half);
		if (run > 0) {
			parts.add(new int[] { left, top, left + run, top + thickness });
		}
		return parts;
	}

	/** The length of border those rectangles run along, the overlap at the corners aside. */
	public static int drainLength(float share, int size) {
		return Math.round(clamp(share) * 4 * size);
	}

	private static float clamp(float value) {
		return value < 0.0F ? 0.0F : value > 1.0F ? 1.0F : value;
	}
}
