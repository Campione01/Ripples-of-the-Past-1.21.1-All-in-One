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
	/** The air at each side of a sector, and each of the lines along its edges: pixels at any scale of the wheel. */
	public static final double SEAM_PIXELS = 1;
	public static final double LINE_PIXELS = 1;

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

	/**
	 * The lines along a sector's edges, a pixel each at any scale of the wheel: the ink along both arcs, the metal beside it
	 * where the light from the upper left falls on it and where it does not, the dark lip along the two sides (0: none).
	 */
	public record Metal(int ink, int light, int shade, int side) {}

	/** The abilities' ring: the iron of the bars' housing. */
	public static final Metal IRON = new Metal(0xDC161820, 0xE29097A8, 0xDC404554, 0x62161820);
	/** The band round it. */
	public static final Metal PLATINUM = new Metal(0xDC201C16, 0xE8DDD6C4, 0xDC888174, 0x58201C16);
	public static final Metal EMPTY_PLATINUM = new Metal(0x60201C16, 0x66CFC8B6, 0x5A7C766A, 0);
	/** What is closed, in either ring; the same while it is pointed at. */
	public static final Metal CLOSED_IRON = new Metal(0xCC161820, 0xCC767D8E, 0xCC3D4250, 0x62161820);
	public static final Metal CLOSED_POINTED_IRON = new Metal(0xE0161820, 0xDCBAC2D2, 0xD06A7284, 0x908C94A6);

	/**
	 * The gold round the sector pointed at, a pixel for each line: along the outer arc the ink, the bright line in the light and
	 * out of it, and the darker step inside of it; along the inner arc the ink and one line; along the sides the same two.
	 */
	public record Gold(int ink, int light, int shade, int step, int inner, int sideInk, int side) {}

	/** The two steps of the stamina bar's housing in Resolve mode, and their paler kin for the band round the abilities. */
	public static final Gold INNER_GOLD = new Gold(0xEE241908, 0xFCF6E4A2, 0xF6E4C05E, 0xECB68B30, 0xE0C89E40, 0xC4241908, 0xE4DEC06C);
	public static final Gold OUTER_GOLD = new Gold(0xF0241C0E, 0xFCF8EFD0, 0xF6EAD594, 0xECC29B44, 0xE0D8BC74, 0xBC241C0E, 0xE4E8D496);
	/** A band under so many pixels wide has no room for the darker step. */
	public static final double STEP_LEAST_BAND = 15;

	/** The grounds: the dark of a skill slot's inside, as see-through as they were, with the grain of {@link WheelRingArt} on them. */
	public static final int INNER_BODY = 0x8E232420;
	public static final int OUTER_BODY = 0x862B2A24;
	public static final int EMPTY_BODY = 0x4822221E;
	/** An ability that is locked. */
	public static final int CLOSED_BODY = 0x841D1F24;
	/** The ability or slot that is chosen, while another sector or none is pointed at. */
	public static final int CURRENT_BODY = 0x98332F23;
	/** The sector pointed at. */
	public static final int INNER_HOVERED_BODY = 0xB646381F;
	public static final int OUTER_HOVERED_BODY = 0xB84C412A;
	/** One pointed at that cannot be picked. */
	public static final int CLOSED_HOVERED_BODY = 0x982A2D35;
	/**
	 * An entry that goes away: the share of its time still to run, a deeper gold than the lines round a sector pointed at and
	 * strong enough to stay warm before a blue sky, and the last of it, each also pointed at; then the share gone.
	 */
	public static final int TIME_LEFT_BODY = 0x98BC8414;
	public static final int TIME_LEFT_HOVERED_BODY = 0xA8C88E1C;
	public static final int TIME_LEFT_LOW_BODY = 0xB45A2226;
	public static final int TIME_LEFT_LOW_HOVERED_BODY = 0xBC68282C;
	public static final int TIME_GONE_BODY = 0x5618191B;

	public static final int NUMBER = 0xE0FFFFFF;
	public static final int NUMBER_HOVERED = 0xFFFFF0B8;
	public static final int NUMBER_CLOSED = 0xC8B8BEC8;
	/** The name of a locked ability pointed at (RGB). */
	public static final int LOCKED_NAME = 0xA8ADB8;

	public static final int FADE_IN_MILLIS = 80;
	public static final int GROWTH_MILLIS = 60;

	private WheelRingStyle() {}
}
