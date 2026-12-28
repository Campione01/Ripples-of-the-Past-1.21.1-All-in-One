package rotp.addons.twoh.client.overwrite.page;

import rotp.core.client.ui.hamonkit.HamonLayout;

/**
 * Where the Truth Page's window goes on a screen of {@code width} x {@code height} GUI pixels, in the core's Hamon
 * window kit (R775): the window as large as fits, up to 430 x 292, its tabs on the left, its name on the frame, and the
 * two columns on the inside with the divider between them. The columns keep the widths and height they had in the
 * paper window (420 x 286), which the 640 x 400 gate cleared of cut text; the kit's thicker frame takes the rest. Pure,
 * so the page's sizes can be checked at every GUI scale.
 */
public record PageLayout(int x, int y, int w, int h, int lineY, int top, int bottom, int leftX, int leftW, int divider,
        int rightX, int rightW) {
    public static final int MAX_W = 430;
    public static final int MAX_H = 292;
    static final int MIN_W = 310;
    static final int MIN_H = 186;
    /** The tabs stand 28 pixels out on the left (the kit's: 32 long, 4 under the window). */
    public static final int TABS_OUT = HamonLayout.TAB_LENGTH - 4;
    static final int MARGIN = 8;
    /** The columns start this far into the inside, clear of the frame's inner shadow. */
    static final int PAD = 4;
    static final int KIND_LABEL_GAP = 2;
    private static final int DETAIL_TITLE_GAP = 4;
    /** Between a list and the detail under it. */
    static final int DETAIL_GAP = 4;

    public static PageLayout of(int screenW, int screenH) {
        // below 338 GUI pixels the window gives up its minimum rather than run off the right edge
        int w = Math.min(screenW - TABS_OUT, Math.max(MIN_W, Math.min(MAX_W, screenW - TABS_OUT - 2 * MARGIN)));
        int h = Math.max(MIN_H, Math.min(MAX_H, screenH - 2 * MARGIN));
        int x = TABS_OUT + Math.max(0, (screenW - w - TABS_OUT) / 2);
        int y = Math.max(0, (screenH - h) / 2);
        int lineY = y + HamonLayout.INSIDE_TOP;
        int top = lineY + PAD;
        int bottom = y + h - HamonLayout.INSIDE_BOTTOM - PAD;
        int divider = x + w / 2;
        int leftX = x + HamonLayout.INSIDE_LEFT + PAD;
        int leftW = divider - 2 - leftX;
        int rightX = divider + 3;
        int rightW = x + w - HamonLayout.INSIDE_RIGHT - PAD - rightX;
        return new PageLayout(x, y, w, h, lineY, top, bottom, leftX, leftW, divider, rightX, rightW);
    }

    public record DetailTitle(int iconOffset, int labelGap) {}

    /** Place four pixels between the fitted title, kind icon and kind label. */
    public static DetailTitle detailTitle(int fittedTitleWidth) {
        return new DetailTitle(fittedTitleWidth + DETAIL_TITLE_GAP, DETAIL_TITLE_GAP);
    }

    /**
     * Where the detail under a list starts: at the bottom of its column, while at least one row of the list stays above
     * it. In a smaller window it takes the list's place, for it holds the buttons.
     */
    static int detailTop(int listTop, int bottom, int detailH, int rowH) {
        int top = bottom - detailH;
        return top - DETAIL_GAP - listTop < rowH ? listTop : top;
    }

    /** The tab column's left edge (the kit's: the window's left edge less 28). */
    public int tabsX() {
        return x - TABS_OUT;
    }
}
