package rotp.core.client.ui.hamonkit;

/**
 * Where the Hamon window and its parts go. The window is 330 x 290 where the screen has room for it and its side tabs,
 * each side shrinking to fit a smaller screen, never under 1.16's 230 x 227. The frame is hamon_window.png's 230 x 227
 * window nine-sliced: its corners as they are, its edges repeated.
 */
public final class HamonLayout {
	public static final int WIDTH = 330;
	public static final int HEIGHT = 290;
	public static final int MIN_WIDTH = 230;
	public static final int MIN_HEIGHT = 227;
	/** Room kept beside the window for a column of tabs (28) and a little air. */
	public static final int SIDE_ROOM = 32;
	public static final int VERTICAL_MARGIN = 8;

	/** The window in hamon_window.png, and its nine-slice borders: outline, bevel, inner line and the inner shadow. */
	public static final int SOURCE_WIDTH = 230;
	public static final int SOURCE_HEIGHT = 227;
	public static final int BORDER_LEFT = 16;
	public static final int BORDER_TOP = 25;
	public static final int BORDER_RIGHT = 16;
	public static final int BORDER_BOTTOM = 17;
	/** The inside starts this far into the window; the title sits on the frame above it. */
	public static final int INSIDE_LEFT = 9;
	public static final int INSIDE_TOP = 18;
	public static final int INSIDE_RIGHT = 9;
	public static final int INSIDE_BOTTOM = 9;
	public static final int TITLE_X = 8;
	public static final int TITLE_Y = 6;

	/** A slot of hamon_window_2.png, and the step of a grid of them. */
	public static final int SLOT = 26;
	public static final int SLOT_PITCH = 28;
	/** The same slot for one item: its outline and bevel around the item's 16. */
	public static final int ITEM_SLOT = 20;
	/** A left tab of screen_tabs.png: 32 long, 28 high, its inner 4 under the window. */
	public static final int TAB_LENGTH = 32;
	public static final int TAB_HEIGHT = 28;
	/** The window's marks: 8 square on hamon_window.png's row 206. */
	public static final int MARK = 8;
	public static final int MARK_V = 206;
	public static final int SCROLL_BAR_WIDTH = 6;
	public static final int MIN_THUMB = 32;

	/** The long bar: its left cap, the units of one window each (u, width), and the tail with the last window. */
	public static final int BAR_HEIGHT = 7;
	public static final int BAR_CAP = 21;
	public static final int BAR_TAIL = 37;
	public static final int BAR_TAIL_U = 157;
	public static final int BAR_V = 227;
	static final int[][] BAR_UNITS = {{21, 45}, {66, 46}, {112, 45}};
	/** The fill strips of bar_fill.png: 192 wide, the full fill on rows 0 to 4, the part fill on rows 5 to 9. */
	public static final int FILL_WIDTH = 192;
	public static final int FILL_HEIGHT = 5;

	private HamonLayout() {}

	public record Box(int x, int y, int width, int height) {
		public int right() {
			return x + width;
		}

		public int bottom() {
			return y + height;
		}

		/** The inside of a window box, where its content goes. */
		public Box inside() {
			return new Box(x + INSIDE_LEFT, y + INSIDE_TOP, width - INSIDE_LEFT - INSIDE_RIGHT,
					height - INSIDE_TOP - INSIDE_BOTTOM);
		}
	}

	public static int windowWidth(int screenWidth) {
		return Math.max(MIN_WIDTH, Math.min(WIDTH, screenWidth - 2 * SIDE_ROOM));
	}

	public static int windowHeight(int screenHeight) {
		return Math.max(MIN_HEIGHT, Math.min(HEIGHT, screenHeight - 2 * VERTICAL_MARGIN));
	}

	/** The window centred on a screen of this size. */
	public static Box window(int screenWidth, int screenHeight) {
		int width = windowWidth(screenWidth);
		int height = windowHeight(screenHeight);
		return new Box((screenWidth - width) / 2, (screenHeight - height) / 2, width, height);
	}

	/** How long a bar of {@code units} units is. */
	public static int barLength(int units) {
		int length = BAR_CAP + BAR_TAIL;
		for (int i = 0; i < units; i++) {
			length += BAR_UNITS[i % 3][1];
		}
		return length;
	}

	/** The most units a bar has that fits in {@code room}. */
	public static int barUnitsFor(int room) {
		int units = 0;
		while (barLength(units + 1) <= room) {
			units++;
		}
		return units;
	}

	/** The pixels of a bar's fill that {@code share} (0 to 1) covers. */
	public static int fillPixels(int length, float share) {
		int interior = length - 2;
		return Math.max(0, Math.min(interior, Math.round(interior * share)));
	}

	/**
	 * The column of a fill strip that column {@code x} of a fill {@code length} long shows: a short fill keeps the strip's
	 * start and its last two columns; a long one repeats column 3 between the strip's first and last three.
	 */
	public static int fillColumn(int x, int length) {
		if (length <= FILL_WIDTH) {
			return x < length - 2 ? x : FILL_WIDTH - (length - x);
		}
		if (x < 3) {
			return x;
		}
		if (x >= length - 3) {
			return FILL_WIDTH - (length - x);
		}
		return 3;
	}
}
