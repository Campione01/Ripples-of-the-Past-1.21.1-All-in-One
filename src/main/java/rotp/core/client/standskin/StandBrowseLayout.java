package rotp.core.client.standskin;

/**
 * Where the Stands to browse go beside the skins tab's window: a column on its left, as wide as the screen leaves between
 * the menu's tabs, with the Stands' names and a search when there is room for them, else their icons alone.
 */
public final class StandBrowseLayout {
	/** The skins tab's window (IJojoMenuScreen.DEFAULT_WIDTH). */
	public static final int WINDOW_WIDTH = 230;
	/** How far the menu's tabs stand out on either side of its frame. */
	public static final int TAB_OUT = 28;
	public static final int GAP = 2;
	public static final int MAX_WIDTH = 140;
	/** Narrower than this, the column shows the Stands' icons alone, with no search. */
	public static final int NAMES_WIDTH = 96;
	public static final int ICONS_WIDTH = 26;
	public static final int ROW_HEIGHT = 20;
	public static final int PAD = 5;
	public static final int SEARCH_HEIGHT = 18;
	private static final int MARGIN = 2;

	private StandBrowseLayout() {}

	/** The column's width on a screen this wide. */
	public static int width(int screenWidth) {
		int room = screenWidth - WINDOW_WIDTH - GAP - 2 * TAB_OUT - 2 * MARGIN;
		return room >= NAMES_WIDTH ? Math.min(MAX_WIDTH, room) : ICONS_WIDTH;
	}

	public static boolean showsNames(int columnWidth) {
		return columnWidth >= NAMES_WIDTH;
	}

	/** The frame's left edge (the column's, or the window's with no column), the frame centred on the screen. */
	public static int frameX(int screenWidth, int columnWidth) {
		return (screenWidth - frameWidth(columnWidth)) / 2;
	}

	/** The frame's width: the window, and the column with its gap when there is one (columnWidth 0 for none). */
	public static int frameWidth(int columnWidth) {
		return columnWidth > 0 ? columnWidth + GAP + WINDOW_WIDTH : WINDOW_WIDTH;
	}

	/** The top of the column's rows, under the search when it has one. */
	public static int rowsTop(int columnY, int columnWidth) {
		return columnY + PAD + (showsNames(columnWidth) ? SEARCH_HEIGHT + 4 : 0);
	}
}
