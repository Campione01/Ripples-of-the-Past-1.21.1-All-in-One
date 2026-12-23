package rotp.core.client.ui;

/**
 * The R775 wheel's measures and colours, each once: what is painted ({@link WheelRingArt}), what is placed and where the
 * pointer goes from one ring to the other are read here. Lengths are GUI units from the wheel's centre at scale 1, colours
 * ARGB. Kept free of client classes for the tests.
 */
public final class WheelRingStyle {
	/** Nearer the centre than this the pointer picks nothing. */
	public static final double DEAD_CENTRE = 22;
	/** The abilities' ring. */
	public static final double INNER_FROM = 60;
	public static final double INNER_TO = 88;
	public static final double INNER_ICONS = 74;
	/** The band round it: the arc of the bar's extra row and an add-on's ring. */
	public static final double OUTER_FROM = 92;
	public static final double OUTER_TO = 114;
	public static final double OUTER_ICONS = 103;
	/** How far the sector pointed at grows outwards, in pixels at any scale of the wheel, and how far its icon goes with it. */
	public static final int HOVERED_GROWTH = 2;
	public static final int HOVERED_ICON_STEP = 1;
	/** From here on the pointer is in the outer band: where the abilities' ring ends when it is pointed at. */
	public static final double REACH = INNER_TO + HOVERED_GROWTH;
	/** The keys' numbers: outside the abilities' ring, or in its hollow where the outer band is taken. */
	public static final double INNER_NUMBERS = 96;
	public static final double INNER_NUMBERS_IN_HOLLOW = 50;
	public static final double OUTER_NUMBERS = 122;
	/** From the middle of a number to its far edge, at most. */
	public static final int NUMBER_HALF = 7;
	/** The air at each side of a sector, and a line along its outer arc: pixels at any scale of the wheel. */
	public static final double SEAM_PIXELS = 1;
	public static final double LINE_PIXELS = 1.05;

	/**
	 * On a screen under so many GUI units high the wheel is drawn at this scale over the crosshair, its icons and numbers at
	 * their full size, instead of moving up from the line over the hotbar; smaller where the outer band is taken, with icons
	 * that the narrow bands hold.
	 */
	public static final int SMALL_SCREEN_HEIGHT = 320;
	public static final float SMALL_SCALE = 0.75F;
	public static final float SMALL_SCALE_TWO_RINGS = 0.62F;
	/** An icon's side there, in GUI units. */
	public static final int SMALL_ICONS_TWO_RINGS = 12;
	/** The abilities' numbers there, in GUI units of the screen: full-size digits want a little more air than the scale leaves. */
	public static final double SMALL_INNER_NUMBERS = 74;
	/** For them the wheel goes up from the crosshair by so much at most; where that is not enough they stand in the hollow. */
	public static final int SMALL_MOST_RISE = 6;

	public static final int INNER_BODY = 0x8A282C36;
	public static final int OUTER_BODY = 0x882C303C;
	public static final int EMPTY_BODY = 0x441A1D24;
	/** The ability or slot that is chosen, while another sector or none is pointed at. */
	public static final int CURRENT_BODY = 0x9C3A362A;
	/** The sector pointed at, the line along its outer arc, the fainter one along its other edges. */
	public static final int INNER_HOVERED_BODY = 0xC23C321E;
	public static final int INNER_HOVERED_ARC = 0xF5F2D87C;
	public static final int INNER_HOVERED_EDGE = 0x78D4BA6A;
	public static final int OUTER_HOVERED_BODY = 0xC4423A28;
	public static final int OUTER_HOVERED_ARC = 0xF5F4E4B4;
	public static final int OUTER_HOVERED_EDGE = 0x78D8CCA0;
	/** The line right outside of the outer arc's. */
	public static final int HOVERED_ARC_INK = 0xCC1E1910;
	/** One pointed at that cannot be picked. */
	public static final int CLOSED_HOVERED_BODY = 0xA83C4250;
	public static final int CLOSED_HOVERED_ARC = 0x968E96A4;
	/** An entry that goes away: the share of its time still to run, the last of it, the share gone. */
	public static final int TIME_LEFT_BODY = 0x96362F22;
	public static final int TIME_LEFT_LOW_BODY = 0xC47A2624;
	public static final int TIME_GONE_BODY = 0x4E14161C;

	public static final int NUMBER = 0xE0FFFFFF;
	public static final int NUMBER_HOVERED = 0xFFFFF0B8;
	public static final int NUMBER_CLOSED = 0xC8B8BEC8;
	/** The name of a locked ability pointed at (RGB). */
	public static final int LOCKED_NAME = 0xA8ADB8;

	public static final int FADE_IN_MILLIS = 80;
	public static final int GROWTH_MILLIS = 60;

	private WheelRingStyle() {}
}
