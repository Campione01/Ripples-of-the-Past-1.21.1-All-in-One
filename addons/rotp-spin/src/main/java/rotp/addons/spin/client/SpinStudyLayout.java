package rotp.addons.spin.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the Spin pages' parts go in the 1.16 Hamon window (330 x 290 where there is room, never under 230 x 227): the
 * mastery line with the teacher at its end, the long bar of the mastery under it, the rows of slots with their bar, and
 * on the techniques page the bottom row of the search and the two learn buttons. Everything lines up with the long bar.
 * No client classes, so the contract can check it.
 */
record SpinStudyLayout(Box window, Box inside, int left, int width, int barUnits, int textY, int barY, int listTop,
        int listBottom, int bottomY, int searchWidth, int learnX, int learnWidth, int allX, int allWidth) {
    static final int PITCH = HamonLayout.SLOT_PITCH;
    static final int SLOT = HamonLayout.SLOT;
    static final int ICON = 16;
    static final int CONTROL = 20;
    static final int GAP = 4;
    static final int TEXT_Y = 5;
    static final int BAR_Y = 16;
    static final int LIST_Y = 28;
    static final int BOTTOM = 6;
    /** The search keeps this much however long the learn-all words are; a button too narrow scrolls its words. */
    static final int MIN_SEARCH = 80;

    /** A page's layout; {@code learn} and {@code learnAll} are the widths of the two buttons' words. */
    static SpinStudyLayout forScreen(int screenWidth, int screenHeight, boolean skills, int learn, int learnAll) {
        Box window = HamonLayout.window(screenWidth, screenHeight);
        Box inside = window.inside();
        int units = HamonLayout.barUnitsFor(inside.width() - 16);
        int width = HamonLayout.barLength(units);
        int left = inside.x() + (inside.width() - width) / 2;
        int bottomY = inside.bottom() - BOTTOM - CONTROL;
        int learnWidth = Math.max(40, learn + 12);
        int allWidth = Math.max(60, Math.min(learnAll + 16, width - learnWidth - 2 * GAP - MIN_SEARCH));
        int searchWidth = width - learnWidth - allWidth - 2 * GAP;
        int learnX = left + searchWidth + GAP;
        int listBottom = skills ? bottomY - GAP : inside.bottom() - BOTTOM;
        return new SpinStudyLayout(window, inside, left, width, units, inside.y() + TEXT_Y, inside.y() + BAR_Y,
                inside.y() + LIST_Y, listBottom, bottomY, searchWidth, learnX, learnWidth, learnX + learnWidth + GAP, allWidth);
    }

    int right() {
        return left + width;
    }

    int scrollX() {
        return right() - HamonLayout.SCROLL_BAR_WIDTH;
    }

    /** The rows' right end, before their bar. */
    int rowRight() {
        return scrollX() - 2;
    }

    int textX() {
        return left + SLOT + GAP;
    }

    int viewport() {
        return listBottom - listTop;
    }

    double maxScroll(int rows) {
        return Math.max(0, rows * PITCH - viewport());
    }

    /** The row of {@code rows} under the mouse with the list scrolled {@code scroll}, or -1. */
    int rowAt(double mouseX, double mouseY, double scroll, int rows) {
        if (mouseX < left || mouseX >= rowRight() || mouseY < listTop || mouseY >= listBottom) return -1;
        // The rows are drawn at the rounded offset; hit them at the same one.
        int index = (int) Math.floor((mouseY - listTop + Math.round(scroll)) / PITCH);
        return index >= 0 && index < rows ? index : -1;
    }

    /** The clear cross at the search field's end, 8 x 7. */
    int clearX() {
        return left + searchWidth - 12;
    }
}
