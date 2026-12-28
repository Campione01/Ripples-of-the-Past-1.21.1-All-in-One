package rotp.addons.sbrextras.client.plate;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the race roster's parts go in the Hamon window (330 x 290 where there is room, never under 1.16's 230 x 227):
 * the world's rule line when numbers may repeat, the search, the riders' rows with their bar, the status line, then the
 * two rows of buttons. Apart from the screen so it can be checked without a game.
 */
public record RaceRosterLayout(Box window, Box inside, int left, int width, int noteY, int searchY, int listTop,
        int listBottom, int scrollX, int statusY, int upperY, int lowerY) {
    /** A rider's row: a slot with the rider's face, the number and name beside it. */
    public static final int PITCH = HamonLayout.SLOT_PITCH;
    public static final int SLOT = HamonLayout.SLOT;
    public static final int FACE = 16;
    public static final int CONTROL = 20;
    public static final int GAP = 4;
    /** The first line's top, and the room under the last buttons, inside the window. */
    public static final int TOP = 4;
    public static final int BOTTOM = 6;
    public static final int LINE = 9;

    public static RaceRosterLayout forScreen(int screenWidth, int screenHeight, boolean note) {
        Box window = HamonLayout.window(screenWidth, screenHeight);
        Box inside = window.inside();
        int left = inside.x() + 8;
        int width = inside.width() - 16;
        int noteY = inside.y() + TOP + 1;
        int searchY = note ? noteY + LINE + GAP : inside.y() + TOP;
        int lowerY = inside.bottom() - BOTTOM - CONTROL;
        int upperY = lowerY - GAP - CONTROL;
        int statusY = upperY - GAP - LINE;
        return new RaceRosterLayout(window, inside, left, width, noteY, searchY, searchY + CONTROL + GAP, statusY - GAP,
                left + width - HamonLayout.SCROLL_BAR_WIDTH, statusY, upperY, lowerY);
    }

    public int viewport() {
        return listBottom - listTop;
    }

    /** The rows' right end, before their bar. */
    public int rowRight() {
        return scrollX - 2;
    }

    public double maxScroll(int rows) {
        return Math.max(0, rows * PITCH - viewport());
    }

    /** The row of {@code rows} under the mouse with the list scrolled {@code scroll}, or -1. */
    public int rowAt(double mouseX, double mouseY, double scroll, int rows) {
        if (mouseX < left || mouseX >= rowRight() || mouseY < listTop || mouseY >= listBottom) return -1;
        int index = (int) Math.floor((mouseY - listTop + scroll) / PITCH);
        return index >= 0 && index < rows ? index : -1;
    }

    /** The upper row's three buttons (offer, recipient, accept) share the width. */
    public int thirdX(int index) {
        return left + index * ((width - 2 * GAP) / 3 + GAP);
    }

    public int thirdWidth(int index) {
        int third = (width - 2 * GAP) / 3;
        return index == 2 ? width - 2 * (third + GAP) : third;
    }
}
