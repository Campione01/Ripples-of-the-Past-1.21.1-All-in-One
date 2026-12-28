package rotp.addons.d4c.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * D4C's two selectors as lists in the Hamon window, kept free of game classes so the module's tests can check them: a
 * slot with its icon and the name after it, one row each 28 pixels down from {@code top} in the window's inside, and
 * the core's scroll bar at the inside's right when the rows run past its bottom. The dimension list has its search
 * field under the rows, as the Gold Experience window has its own under its grid.
 */
public final class D4CSlotList {
    /** A text line above the list (the dimension in force), as the Gold Experience window places its own. */
    public static final int TEXT_Y = 5;
    /** The first row under that line; a list without it starts at {@link #TEXT_Y}. */
    public static final int BELOW_TEXT = 18;
    public static final int PITCH = HamonLayout.SLOT_PITCH;
    public static final int SLOT = HamonLayout.SLOT;
    public static final int LEFT = 4;
    public static final int BOTTOM_ROOM = 4;
    public static final int ICON_INSET = 5;
    /** From a row's slot to its name, and the name's height in the slot. */
    public static final int NAME_X = SLOT + 4;
    public static final int NAME_Y = 9;
    /** The search field's height, vanilla's text field. */
    public static final int CONTROL = 20;
    /** The field and the gap above it, under the rows. */
    public static final int SEARCH_ROOM = CONTROL + 4;

    private final Box window;
    private final Box inside;
    private final int top;
    private final int rows;
    private final boolean search;

    private D4CSlotList(Box window, int top, int rows, boolean search) {
        this.window = window;
        this.inside = window.inside();
        this.top = top;
        this.rows = Math.max(0, rows);
        this.search = search;
    }

    /** The list on a screen of this size, its first row {@code top} into the window's inside. */
    public static D4CSlotList of(int screenWidth, int screenHeight, int top, int rows) {
        return new D4CSlotList(HamonLayout.window(screenWidth, screenHeight), top, rows, false);
    }

    /** The same with a search field under the rows. */
    public static D4CSlotList withSearch(int screenWidth, int screenHeight, int top, int rows) {
        return new D4CSlotList(HamonLayout.window(screenWidth, screenHeight), top, rows, true);
    }

    public Box window() {
        return window;
    }

    public Box inside() {
        return inside;
    }

    public int rows() {
        return rows;
    }

    public int left() {
        return inside.x() + LEFT;
    }

    public int top() {
        return inside.y() + top;
    }

    public int bottom() {
        return inside.bottom() - BOTTOM_ROOM - (search ? SEARCH_ROOM : 0);
    }

    /** The search field: under the rows, as wide as they are with their scroll bar. */
    public int fieldX() {
        return left();
    }

    public int fieldY() {
        return inside.bottom() - BOTTOM_ROOM - CONTROL;
    }

    public int fieldWidth() {
        return scrollX() + HamonLayout.SCROLL_BAR_WIDTH - left();
    }

    public int viewport() {
        return Math.max(0, bottom() - top());
    }

    /** The scroll bar's x, at the inside's right. */
    public int scrollX() {
        return inside.right() - BOTTOM_ROOM - HamonLayout.SCROLL_BAR_WIDTH;
    }

    /** Where a row's name ends: before the scroll bar. */
    public int nameRight() {
        return scrollX() - 4;
    }

    /** The rows' height, the last row without the gap after it. */
    public int contentHeight() {
        return rows == 0 ? 0 : rows * PITCH - (PITCH - SLOT);
    }

    public double maxScroll() {
        return Math.max(0, contentHeight() - viewport());
    }

    /** A row's slot top on the screen, the list scrolled {@code scroll} down. */
    public int rowY(int row, double scroll) {
        return top() + row * PITCH - (int) Math.round(scroll);
    }

    /** The row under the mouse, its slot or its name, or -1: the gaps between rows and the scrolled-off parts are none. */
    public int rowAt(double mouseX, double mouseY, double scroll) {
        if (mouseX < left() || mouseX >= nameRight() || mouseY < top() || mouseY >= bottom()) {
            return -1;
        }
        double fromTop = mouseY - top() + Math.round(scroll);
        int row = (int) Math.floor(fromTop / PITCH);
        if (row < 0 || row >= rows || fromTop - row * PITCH >= SLOT) {
            return -1;
        }
        return row;
    }

    /** The scroll that shows {@code row} whole, moving the list as little as it can. */
    public double reveal(int row, double scroll) {
        if (row < 0 || row >= rows) {
            return scroll;
        }
        int rowTop = row * PITCH;
        double to = scroll;
        if (rowTop < to) {
            to = rowTop;
        }
        else if (rowTop + SLOT > to + viewport()) {
            to = rowTop + SLOT - viewport();
        }
        return Math.max(0, Math.min(maxScroll(), to));
    }

    /** The row the arrow keys move to: down from the last row back to the first, up from the first to the last. */
    public int step(int row, boolean down) {
        if (rows == 0) {
            return -1;
        }
        if (row < 0) {
            return down ? 0 : rows - 1;
        }
        return Math.floorMod(row + (down ? 1 : -1), rows);
    }
}
