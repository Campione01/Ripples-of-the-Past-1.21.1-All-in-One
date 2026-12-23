package rotp.core.client.ui.hud_power;

final class CompactStandHotbarWindow {
	private static final int MAX_VISIBLE_SLOTS = 5;
	/** Room an overflow arrow takes beside the bar: the 3-pixel arrow, 2 pixels off the frame and 1 off the key. */
	static final int MARKER_WIDTH = 6;
	static final int MARKER_HEIGHT = 5;
	/**
	 * The R775 look's room for an arrow (SkillSprite), 2 pixels off the row; the other 2 keep it off the key, or are the rail
	 * that closes the row on the right.
	 */
	static final int STEEL_MARKER_WIDTH = SkillSprite.ARROW_LEFT.width + SkillSprite.ARROW_GAP + 2;

	static int markerWidth(boolean classic) {
		return classic ? MARKER_WIDTH : STEEL_MARKER_WIDTH;
	}

	static Range visibleRange(int slotCount, int selectedIndex, boolean compact) {
		int count = Math.max(slotCount, 0);
		if (!compact || count <= MAX_VISIBLE_SLOTS) {
			return new Range(0, count, count);
		}
		int selected = selectedIndex >= 0 && selectedIndex < count ? selectedIndex : 0;
		int start = Math.max(0, Math.min(selected - MAX_VISIBLE_SLOTS / 2,
				count - MAX_VISIBLE_SLOTS));
		return new Range(start, start + MAX_VISIBLE_SLOTS, count);
	}

	/**
	 * The arrow's pixels as {x, y, width, height} from its top-left corner: a column of 1, 3 and 5 pixels, pointing left or
	 * right like the vanilla page arrows.
	 */
	static int[][] markerPixels(boolean pointsLeft) {
		int[][] columns = new int[3][];
		for (int i = 0; i < 3; i++) {
			int height = 1 + 2 * i;
			int x = pointsLeft ? i : 2 - i;
			columns[i] = new int[] { x, (MARKER_HEIGHT - height) / 2, 1, height };
		}
		return columns;
	}

	record Range(int startInclusive, int endExclusive, int count) {
		boolean hiddenBefore() {
			return startInclusive > 0;
		}

		boolean hiddenAfter() {
			return endExclusive < count;
		}
	}

	private CompactStandHotbarWindow() {}
}
