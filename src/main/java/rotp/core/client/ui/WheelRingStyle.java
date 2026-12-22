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
	/** How far the sector pointed at grows outwards, and how far its icon goes with it. */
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
	/** The air at each side of a sector and the rim of the one pointed at: pixels at any scale of the wheel. */
	public static final double SEAM_PIXELS = 1;
	public static final double RIM_PIXELS = 1.05;

	public static final int INNER_BODY = 0x7E16181E;
	/** The ability or slot that is chosen, while another sector or none is pointed at. */
	public static final int CURRENT_BODY = 0x9026241E;
	public static final int INNER_HOVERED_BODY = 0xAC3B3320;
	public static final int INNER_HOVERED_RIM = 0xF0EAD48A;
	public static final int OUTER_BODY = 0x7A22242C;
	public static final int EMPTY_BODY = 0x3816181E;
	public static final int OUTER_HOVERED_BODY = 0xB2443C29;
	public static final int OUTER_HOVERED_RIM = 0xF4F2E5BC;
	/** An entry that goes away: the share of its time still to run, the last of it, the share gone. */
	public static final int TIME_LEFT_BODY = 0x96362F22;
	public static final int TIME_LEFT_LOW_BODY = 0xA4462020;
	public static final int TIME_GONE_BODY = 0x4E14161C;

	public static final int INNER_NUMBER = 0xBEFFFFFF;
	public static final int INNER_NUMBER_HOVERED = 0xFFF5E088;
	public static final int INNER_NUMBER_UNUSABLE = 0xBE888E9A;
	public static final int OUTER_NUMBER = 0xAFFFFFFF;
	public static final int OUTER_NUMBER_HOVERED = 0xFFF5E5B2;
	public static final int OUTER_NUMBER_UNUSABLE = 0xAF888C94;
	/** The numbers of the ring whose keys the other ring has now. */
	public static final int IDLE_NUMBER_ALPHA = 0x5A;

	public static final int FADE_IN_MILLIS = 80;
	public static final int GROWTH_MILLIS = 60;

	private WheelRingStyle() {}
}
