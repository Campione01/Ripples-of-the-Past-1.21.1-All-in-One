package rotp.core.client.ui.screen_jojomenu;

/**
 * Where Choose Lifeform's paper window puts its parts on a screen of a given size. The window narrows to 180 wide; a
 * short one drops the line under the title, and a narrow one gives the footer's buttons two rows. The birth order
 * slots (創生後指令) get a row of their own under the search when the window keeps two rows of choices with it;
 * otherwise ({@link #birthRow} false) they sit at the end of the search row. The filter row ends in the grid and list view
 * buttons; the life points meter ends the line under the title, or the title row itself in a short window.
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
    /** A gene's tile: a line more under its frame for the copy's time. */
    public static final int GENE_TILE_HEIGHT = 62;
    /** The 1.16 frame on a tile, the portrait in its well, and the name's line under it. */
    public static final int TILE_FRAME_WIDTH = 44;
    public static final int TILE_FRAME_HEIGHT = 36;
    public static final int TILE_PORTRAIT = 28;
    public static final int TILE_NAME_Y = TILE_FRAME_HEIGHT + 2;
    /** The frame and portrait at a list row's left. */
    public static final int ROW_FRAME = 24;
    public static final int ROW_PORTRAIT = 18;
    /** The line under the title keeps at least this much for "Selected: ..." beside the meter's label; else no label. */
    public static final int SUMMARY_MIN = 80;
    /** The chosen one's name is shortened down to this before its status, then its points, are dropped. */
    public static final int NAME_MIN = 24;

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

    /** The left of the grid view's square button (the list view's is right of it): both end the filter row. */
    public int viewButtonX(boolean list) {
        return list ? right() - CONTROL : right() - 2 * CONTROL - GAP;
    }

    /** The left of the filter button {@code index} of {@code count} (All, Favourites, New, and Genes when it shows). */
    public int filterX(int index, int count) {
        return left() + index * (filterRoom() / count);
    }

    /** The width of the filter button {@code index} of {@code count}: the last one takes what the division leaves. */
    public int filterWidth(int index, int count) {
        int each = filterRoom() / count;
        return index == count - 1 ? filterRoom() - index * each : each;
    }

    private int filterRoom() {
        return viewButtonX(false) - GAP - left();
    }

    /**
     * Whether the meter keeps its "Life points" label on the line under the title: only when "Selected: ..." keeps
     * {@link #SUMMARY_MIN} beside it. Over the title row (a short window) the meter never has its label.
     */
    public boolean meterLabel(int meterWithLabel) {
        return summaryLine && inner() - meterWithLabel - GAP >= SUMMARY_MIN;
    }

    /**
     * {@link #meterLabel(int)}, and the chosen one's status still fits beside the labelled meter (see {@link #summary}):
     * whether the choice fits says more than the meter's name, so the label goes first.
     */
    public boolean meterLabel(int meterWithLabel, int prefix, int name, int points, int status) {
        return meterLabel(meterWithLabel)
                && (status == 0 || summary(inner() - meterWithLabel - GAP, prefix, name, points, status).status());
    }

    /**
     * What of "Selected: name · points  status" fits in {@code room}: the name shortened first (to {@link #NAME_MIN}), then
     * the status dropped, then the points; the name's width is what is left for it.
     */
    public record Summary(int nameWidth, boolean points, boolean status) {}

    public static Summary summary(int room, int prefix, int name, int points, int status) {
        if (prefix + name + points + status <= room) {
            return new Summary(name, true, true);
        }
        if (room - prefix - points - status >= NAME_MIN) {
            return new Summary(room - prefix - points - status, true, true);
        }
        if (room - prefix - points >= NAME_MIN) {
            return new Summary(Math.min(name, room - prefix - points), true, false);
        }
        return new Summary(Math.max(0, Math.min(name, room - prefix)), false, false);
    }
}
