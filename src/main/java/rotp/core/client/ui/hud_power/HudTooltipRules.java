package rotp.core.client.ui.hud_power;

import java.util.List;

/**
 * R773 PF-2-V: where the tooltip of a skill bar slot goes. It opens below the slot, and what it lists includes the warning the
 * HUD already draws under the bar, so on a small screen the paper lay over the same red line and the two read as one blurred
 * text. It now goes to the first of below, above, right and left of the slot that holds it on the screen and off the warning.
 * Kept free of client classes so a check can run it.
 */
public final class HudTooltipRules {
	/** Vanilla's padding and one-pixel edge around the text. */
	public static final int FRAME = 4;

	private HudTooltipRules() {}

	/** A rectangle: left, top, width, height. */
	public record Rect(int x, int y, int width, int height) {
		boolean overlaps(Rect other) {
			return x < other.x + other.width && other.x < x + width && y < other.y + other.height && other.y < y + height;
		}
	}

	/**
	 * The text's top left for a tooltip {@code width} by {@code height} beside the slot: below it as vanilla puts it, unless that
	 * lies on one of the {@code avoid} rectangles (the frame counts) or leaves the screen; then above, right, left; the vanilla
	 * place when none is clear.
	 */
	public static int[] place(int screenWidth, int screenHeight, Rect slot, int width, int height, List<Rect> avoid) {
		int[] below = below(screenWidth, screenHeight, slot, width, height);
		if (avoid.isEmpty() || clear(below, screenWidth, screenHeight, width, height, avoid)) {
			return below;
		}
		int[][] others = {
				{ below[0], slot.y - height - FRAME },
				{ slot.x + slot.width + FRAME, slot.y },
				{ slot.x - width - FRAME, slot.y } };
		for (int[] at : others) {
			if (clear(at, screenWidth, screenHeight, width, height, avoid)) {
				return at;
			}
		}
		return below;
	}

	/** Vanilla's BelowOrAboveWidgetTooltipPositioner. */
	public static int[] below(int screenWidth, int screenHeight, Rect slot, int width, int height) {
		int x = slot.x + 3;
		int y = slot.y + slot.height + 3 + 1;
		if (y + height + 3 > screenHeight) {
			y = slot.y - height - 3 - 1;
		}
		if (x + width > screenWidth) {
			x = Math.max(slot.x + slot.width - width - 3, 4);
		}
		return new int[] { x, y };
	}

	private static boolean clear(int[] at, int screenWidth, int screenHeight, int width, int height, List<Rect> avoid) {
		Rect frame = new Rect(at[0] - FRAME, at[1] - FRAME, width + 2 * FRAME, height + 2 * FRAME);
		if (frame.x < 0 || frame.y < 0 || frame.x + frame.width > screenWidth || frame.y + frame.height > screenHeight) {
			return false;
		}
		for (Rect other : avoid) {
			if (frame.overlaps(other)) {
				return false;
			}
		}
		return true;
	}
}
