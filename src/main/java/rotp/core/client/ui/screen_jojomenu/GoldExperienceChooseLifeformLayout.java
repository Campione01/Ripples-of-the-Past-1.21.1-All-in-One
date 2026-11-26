package rotp.core.client.ui.screen_jojomenu;

/**
 * Where Choose Lifeform's paper window puts its parts on a screen of a given size. The window narrows to 180 wide; a
 * short one drops the line under the title, and a narrow one gives the footer's buttons two rows. The birth order
 * slots (創生後指令) get a row of their own under the search when the window keeps two rows of choices with it;
 * otherwise ({@link #birthRow} false) they sit at the end of the search row.
 */
public record GoldExperienceChooseLifeformLayout(int x, int y, int width, int height, boolean summaryLine,
        int titleY, int searchY, int filterY, int listTop, int listBottom, boolean twoFooterRows, int footerTop,
        int buttonsY, int lastButtonsY, boolean birthRow) {
    public static final int MAX_WIDTH = 340;
    public static final int MIN_WIDTH = 180;
    public static final int MAX_HEIGHT = 300;
    public static final int CONTROL = 18;
    public static final int MARGIN = 9;
    public static final int GAP = 4;
    // lower than this, the window drops the "Selected:" line under its title and says it beside the title
    public static final int SUMMARY_LINE_FROM = 190;
    // narrower than this, the footer's four buttons take two rows
    public static final int ONE_FOOTER_ROW_FROM = 300;
    public static final int LIST_ROW = 26;
    public static final int TILE_WIDTH = 52;
    public static final int TILE_HEIGHT = 50;

    public static GoldExperienceChooseLifeformLayout forScreen(int screenWidth, int screenHeight) {
        return forScreen(screenWidth, screenHeight, false);
    }

    /** {@code birthSlots}: the player's Stand gives birth orders; the layout says where they went. */
    public static GoldExperienceChooseLifeformLayout forScreen(int screenWidth, int screenHeight, boolean birthSlots) {
        GoldExperienceChooseLifeformLayout layout = layOut(screenWidth, screenHeight, birthSlots);
        return layout.birthRow && layout.listBottom - layout.listTop < 2 * LIST_ROW
                ? layOut(screenWidth, screenHeight, false) : layout;
    }

    private static GoldExperienceChooseLifeformLayout layOut(int screenWidth, int screenHeight, boolean birthRow) {
        int width = Math.max(Math.min(MIN_WIDTH, screenWidth - 8), Math.min(MAX_WIDTH, screenWidth - 16));
        int height = Math.min(MAX_HEIGHT, screenHeight - 8);
        int x = (screenWidth - width) / 2;
        int y = (screenHeight - height) / 2;
        boolean summaryLine = height >= SUMMARY_LINE_FROM;
        int titleY = y + 7;
        int searchY = y + (summaryLine ? 32 : 20);
        int filterY = searchY + (birthRow ? 2 : 1) * (CONTROL + GAP);
        int listTop = filterY + CONTROL + 6;
        boolean twoFooterRows = width < ONE_FOOTER_ROW_FROM;
        int footer = twoFooterRows ? 2 * CONTROL + GAP + 10 : CONTROL + 10;
        int footerTop = y + height - footer;
        int buttonsY = footerTop + 5;
        int lastButtonsY = twoFooterRows ? buttonsY + CONTROL + GAP : buttonsY;
        return new GoldExperienceChooseLifeformLayout(x, y, width, height, summaryLine, titleY, searchY, filterY,
                listTop, footerTop - 2, twoFooterRows, footerTop, buttonsY, lastButtonsY, birthRow);
    }

    public int left() {
        return x + MARGIN;
    }

    public int right() {
        return x + width - MARGIN;
    }

    public int inner() {
        return width - 2 * MARGIN;
    }

    public int summaryY() {
        return titleY + 12;
    }

    /** The birth row's top, under the search; meaningful only with {@link #birthRow}. */
    public int birthY() {
        return searchY + CONTROL + GAP;
    }

    /**
     * Whether a birth slot starts its label with "Birth:" (創生後：): only a slot alone in its row. Two side by side are
     * half as wide, so they show the order alone and say what they are in their tooltip.
     */
    public static boolean slotSaysBirth(int slots) {
        return slots < 2;
    }

    /** Tiles in one row of the grid, for a list whose rows are this wide. */
    public static int columns(int rowWidth) {
        return Math.max(1, rowWidth / TILE_WIDTH);
    }
}
