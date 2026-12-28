package rotp.addons.highwaystar.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * The tracking window's places, kept free of game classes so the module's tests can check them: in the Hamon window's
 * inside, the search field on top, the filter tabs in a row under it, then a grid of slots, one creature each, centred
 * before the core's scroll bar at the inside's right.
 */
public final class TrackingLayout {
    public static final int PAD = 4;
    /** Vanilla's text field and button height. */
    public static final int CONTROL = 20;
    public static final int TAB_GAP = 2;
    public static final int SLOT = HamonLayout.SLOT;
    public static final int PITCH = HamonLayout.SLOT_PITCH;
    /** From the tabs to the grid, and from the grid to the scroll bar. */
    public static final int GRID_GAP = 6;
    public static final int BAR_GAP = 2;

    private final Box window;
    private final Box inside;
    private final int tabs;
    private final int count;
    private final int columns;

    private TrackingLayout(Box window, int tabs, int count) {
        this.window = window;
        this.inside = window.inside();
        this.tabs = Math.max(1, tabs);
        this.count = Math.max(0, count);
        this.columns = Math.max(1, (scrollX() - BAR_GAP - fieldX() + PITCH - SLOT) / PITCH);
    }

    /** The window on a screen of this size, with {@code tabs} filter tabs and {@code count} creatures in the grid. */
    public static TrackingLayout of(int screenWidth, int screenHeight, int tabs, int count) {
        return new TrackingLayout(HamonLayout.window(screenWidth, screenHeight), tabs, count);
    }

    public Box window() {
        return window;
    }

    public Box inside() {
        return inside;
    }

    public int count() {
        return count;
    }

    public int fieldX() {
        return inside.x() + PAD;
    }

    public int fieldY() {
        return inside.y() + PAD;
    }

    public int fieldWidth() {
        return inside.width() - 2 * PAD;
    }

    public int tabY() {
        return fieldY() + CONTROL + 3;
    }

    public int tabWidth() {
        return (fieldWidth() - (tabs - 1) * TAB_GAP) / tabs;
    }

    public int tabX(int tab) {
        return fieldX() + tab * (tabWidth() + TAB_GAP);
    }

    public int top() {
        return tabY() + CONTROL + GRID_GAP;
    }

    public int bottom() {
        return inside.bottom() - PAD;
    }

    public int viewport() {
        return Math.max(0, bottom() - top());
    }

    /** The scroll bar's x, at the inside's right. */
    public int scrollX() {
        return inside.right() - PAD - HamonLayout.SCROLL_BAR_WIDTH;
    }

    public int columns() {
        return columns;
    }

    public int gridWidth() {
        return (columns - 1) * PITCH + SLOT;
    }

    /** The grid's left, centred in the room before the scroll bar. */
    public int left() {
        return fieldX() + (scrollX() - BAR_GAP - fieldX() - gridWidth()) / 2;
    }

    public double maxScroll() {
        return TrackingGrid.maxScroll(count, columns, SLOT, PITCH, viewport());
    }

    public int cellX(int index) {
        return left() + index % columns * PITCH;
    }

    /** A slot's top on the screen, the grid scrolled {@code scroll} down. */
    public int cellY(int index, double scroll) {
        return top() + index / columns * PITCH - (int) Math.round(scroll);
    }

    /** The creature whose slot is under the mouse, or -1: the gaps, the empty end of the last row and the scrolled-off parts are none. */
    public int cellAt(double mouseX, double mouseY, double scroll) {
        if (mouseX < left() || mouseX >= left() + gridWidth() || mouseY < top() || mouseY >= bottom()) {
            return -1;
        }
        double fromLeft = mouseX - left();
        double fromTop = mouseY - top() + Math.round(scroll);
        int column = (int) Math.floor(fromLeft / PITCH);
        int row = (int) Math.floor(fromTop / PITCH);
        if (fromLeft - column * PITCH >= SLOT || fromTop - row * PITCH >= SLOT) {
            return -1;
        }
        int index = row * columns + column;
        return index < count ? index : -1;
    }
}
