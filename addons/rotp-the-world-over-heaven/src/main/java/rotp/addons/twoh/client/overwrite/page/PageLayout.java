package rotp.addons.twoh.client.overwrite.page;

/**
 * Where the Truth Page's paper window goes on a screen of {@code width} x {@code height} GUI pixels, in the core's paper
 * style (the JoJo menu's window with its tabs on the right; the settings screen's header): the window as large as fits,
 * up to 420 x 286, the header (the page's name and its rule: one line since the owner's 2026-11-27 call), and the two
 * columns with the divider between them. Pure, so the page's sizes can be checked at every GUI scale.
 */
public record PageLayout(int x, int y, int w, int h, int lineY, int top, int bottom, int leftX, int leftW, int divider,
        int rightX, int rightW) {
    public static final int MAX_W = 420;
    public static final int MAX_H = 286;
    static final int MIN_W = 300;
    static final int MIN_H = 180;
    /** The tabs stand 28 pixels out on the right (IJojoMenuScreen: 32 long, 4 under the window). */
    public static final int TABS_OUT = 28;
    static final int MARGIN = 8;
    /** The header's rule, under the page's name. */
    static final int HEADER_H = 17;
    static final int KIND_LABEL_GAP = 2;
    private static final int DETAIL_TITLE_GAP = 4;

    public static PageLayout of(int screenW, int screenH) {
        int w = Math.max(MIN_W, Math.min(MAX_W, screenW - TABS_OUT - 2 * MARGIN));
        int h = Math.max(MIN_H, Math.min(MAX_H, screenH - 2 * MARGIN));
        int x = Math.max(0, (screenW - w - TABS_OUT) / 2);
        int y = Math.max(0, (screenH - h) / 2);
        int lineY = y + HEADER_H;
        int top = lineY + 4;
        int bottom = y + h - 8;
        int divider = x + w / 2;
        int leftX = x + 8;
        int leftW = divider - 2 - leftX;
        int rightX = divider + 3;
        int rightW = x + w - 8 - rightX;
        return new PageLayout(x, y, w, h, lineY, top, bottom, leftX, leftW, divider, rightX, rightW);
    }

    public record DetailTitle(int iconOffset, int labelGap) {}

    /** Widen a crowded heading using the measured width of the text drawn on the page. */
    public static DetailTitle detailTitle(int rowWidth, int plainTitleWidth, int fittedTitleWidth) {
        int preferredIcon = Math.min(rowWidth / 2, plainTitleWidth + 8) + DETAIL_TITLE_GAP;
        int minimumIcon = fittedTitleWidth + DETAIL_TITLE_GAP;
        return preferredIcon >= minimumIcon
                ? new DetailTitle(preferredIcon, KIND_LABEL_GAP)
                : new DetailTitle(minimumIcon, DETAIL_TITLE_GAP);
    }

    /** The tab column's left edge (IJojoMenuScreen: the window's right edge less 4). */
    public int tabsX() {
        return x + w - 4;
    }
}
