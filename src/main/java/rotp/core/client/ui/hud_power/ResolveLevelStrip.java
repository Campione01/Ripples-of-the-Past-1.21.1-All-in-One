package rotp.core.client.ui.hud_power;

/**
 * The R775 look's Resolve level strip under the Resolve icon (the classic look draws the official pips instead), drawn
 * from its texture in the antique bronze style. The texture holds the empty trough between basalt rails with bronze
 * ends (rows 0-4) and the red fill (rows 5-9), {@link #WIDTH} wide, and in column {@link #WIDTH} the notch put between
 * levels. Pure, so the smoke test checks it without a client.
 */
public final class ResolveLevelStrip {
	/** The strip's length: change it together with the texture to draw a shorter or longer strip. */
	public static final int WIDTH = 32;
	public static final int HEIGHT = 5;
	public static final String TEXTURE = "textures/hud/v1/resolve/level_strip.png";
	public static final int TEXTURE_WIDTH = WIDTH + 1;
	public static final int TEXTURE_HEIGHT = 2 * HEIGHT;
	public static final int V_EMPTY = 0;
	public static final int V_FILL = HEIGHT;
	public static final int U_NOTCH = WIDTH;
	/** The strip's top under the bar's box: a row clear of the kanji's ink frame, level with the pips. */
	public static final int GAP = 2;

	private ResolveLevelStrip() {}

	/** The fill's length for the share of levels reached (0..1). */
	public static int fillWidth(float levelFill) {
		return Math.round(WIDTH * Math.max(0.0F, Math.min(1.0F, levelFill)));
	}

	/** Whether the strip is split into levels: only while each level keeps at least 3 columns. */
	public static boolean showsLevels(int maxLevel) {
		return maxLevel > 1 && maxLevel * 3 <= WIDTH;
	}

	/** The column of the notch before level {@code level} (1..maxLevel-1). */
	public static int notchX(int level, int maxLevel) {
		return WIDTH * level / maxLevel;
	}
}
