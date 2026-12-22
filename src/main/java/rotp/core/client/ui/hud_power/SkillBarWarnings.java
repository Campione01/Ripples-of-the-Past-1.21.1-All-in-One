package rotp.core.client.ui.hud_power;

import rotp.core.client.ui.hud_layout.CoreHudLayout;

/**
 * Where the skill bar's warnings go. The R775 look writes them right of the key rows, wrapped to the room left of the
 * crosshair, so that they add nothing to the bar's height; the ones the key rows' height does not hold go under the bar, as
 * all of them do in the classic look, wrapped to the same end there and to the screen's end in the classic look. No client
 * types, so that a smoke test can ask it.
 */
public final class SkillBarWarnings {
	/** Where a warning's text starts, right of its icon. */
	public static final int TEXT_X = 18;
	/** The height of a warning of one line: its icon's. */
	public static final int ROW = 16;
	/** With less room than this for the text no warning goes beside the key rows; one under the bar has this at the least. */
	public static final int MIN_ROOM = 90;
	private static final int GAP = 4;
	/** The crosshair with what is drawn round it reaches this far from the screen's middle (HudPacker#crosshairArea). */
	private static final int CROSSHAIR = 16;

	private SkillBarWarnings() {}

	/** The left end of the warnings beside key rows that end at {@code rowsRight}. */
	public static int x(int rowsRight) {
		return rowsRight + GAP;
	}

	/** The width the text of a warning beside key rows that end at {@code rowsRight} may take, 0 for too little. */
	public static int textRoom(int rowsRight, int screenWidth) {
		int room = end(screenWidth) - x(rowsRight) - TEXT_X;
		return room >= MIN_ROOM ? room : 0;
	}

	/**
	 * The width the text of a warning under a bar that starts at {@code barX} may take: to where those beside the key rows
	 * end, in the classic look to the screen's end.
	 */
	public static int textRoomUnder(int barX, int screenWidth, boolean classic) {
		return Math.max(MIN_ROOM, (classic ? screenWidth : end(screenWidth)) - barX - TEXT_X);
	}

	/** Where the warnings end in the R775 look: with the bars' column, short of the crosshair. */
	private static int end(int screenWidth) {
		return Math.min(CoreHudLayout.SKILL_BAR_X + CoreHudLayout.SKILL_BAR_BAND, screenWidth / 2 - CROSSHAIR - GAP);
	}

	/** The height of a warning: its icon's, or its lines' without the row under the last one, which holds only shadow. */
	public static int height(int lines, int lineHeight) {
		return Math.max(ROW, lines * lineHeight - 1);
	}

	/** How many of the warnings, the first ones, key rows {@code rowsHeight} high hold beside them. */
	public static int beside(int[] heights, int rowsHeight) {
		int taken = 0;
		for (int i = 0; i < heights.length; i++) {
			taken += heights[i];
			if (taken > rowsHeight) {
				return i;
			}
		}
		return heights.length;
	}

	/** How far under the key rows' top the first of them starts: level with the first row, higher where they need it. */
	public static int top(int firstHeight, int allHeight, int rowsHeight) {
		int level = (PowerHudControlsElement.SLOT_HEIGHT + 2 - firstHeight) / 2;
		return Math.max(0, Math.min(level, rowsHeight - allHeight));
	}
}
