package rotp.core.client.ui.hud_power;

final class CompactStandHotbarWindow {
	private static final int MAX_VISIBLE_SLOTS = 5;
	/** Room an overflow arrow takes beside the bar: the 3-pixel arrow, 2 pixels off the frame and 1 off the key. */
	static final int MARKER_WIDTH = 6;
	static final int MARKER_HEIGHT = 5;
	/**
	 * The R775 look's room for an arrow: its 5 x 7 sprite (SlotFrameAtlas ARROW_LEFT, ARROW_RIGHT), 2 pixels off the slot
	 * frames, which sit a pixel inside the slots (1 off the connected row round them), and 2 off the key.
	 */
	static final int STEEL_MARKER_WIDTH = 8;

	static int markerWidth(boolean classic) {
		return classic ? MARKER_WIDTH : STEEL_MARKER_WIDTH;
	}

	/** The left of an R775 arrow beside slotCount slots that start at slotsX. */
	static int steelArrowX(int slotsX, int slotCount, boolean pointsLeft) {
		return pointsLeft ? slotsX - 6 : slotsX + slotCount * PowerHudControlsElement.SLOT_WIDTH + 3;
	}

	/** The top of an R775 arrow beside slots on the row at y, level with the frames' middle. */
	static int steelArrowY(int y) {
		return y + 7;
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
