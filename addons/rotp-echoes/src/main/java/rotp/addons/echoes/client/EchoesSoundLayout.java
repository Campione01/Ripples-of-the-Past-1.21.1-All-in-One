package rotp.addons.echoes.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where ACT1's sound list goes in the Hamon window, kept free of game classes so the module's tests can check it: the
 * search field over the list at the left, the filters and "Clear Sound" in a column at the right, the core's scroll bar
 * at the list's right; a row 13 high: the favourite star, the sound's icon, its name, and the rename pen on the row
 * under the mouse.
 */
public final class EchoesSoundLayout {
    public static final int PAD = 4;
    public static final int CONTROL = 20;
    public static final int GAP = 6;
    public static final int FILTER_STEP = 22;
    public static final int PITCH = 13;
    public static final int STAR = 10;
    public static final int ICON = 8;
    public static final int NAME_X = 21;
    public static final int PEN = 10;
    /** A wheel notch moves three rows. */
    public static final int WHEEL_ROWS = 3;
    /** The rename window: a field and two buttons under the sound's name. */
    public static final int RENAME_WIDTH = HamonLayout.MIN_WIDTH;
    public static final int RENAME_HEIGHT = 95;

    private final Box window;
    private final Box inside;
    private final int rows;

    private EchoesSoundLayout(Box window, int rows) {
        this.window = window;
        this.inside = window.inside();
        this.rows = Math.max(0, rows);
    }

    public static EchoesSoundLayout of(int screenWidth, int screenHeight, int rows) {
        return new EchoesSoundLayout(HamonLayout.window(screenWidth, screenHeight), rows);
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

    public int filterWidth() {
        return inside.width() >= 280 ? 64 : 52;
    }

    public int filterX() {
        return inside.right() - PAD - filterWidth();
    }

    public int filterY(int index) {
        return inside.y() + PAD + index * FILTER_STEP;
    }

    public int clearY() {
        return inside.bottom() - PAD - CONTROL;
    }

    public int listX() {
        return inside.x() + PAD;
    }

    /** The list's right edge with its scroll bar, and the search field's. */
    public int listRight() {
        return filterX() - GAP;
    }

    public int fieldY() {
        return inside.y() + PAD;
    }

    public int fieldWidth() {
        return listRight() - listX();
    }

    public int listTop() {
        return fieldY() + CONTROL + PAD;
    }

    public int listBottom() {
        return inside.bottom() - PAD;
    }

    public int viewport() {
        return Math.max(0, listBottom() - listTop());
    }

    public int scrollX() {
        return listRight() - HamonLayout.SCROLL_BAR_WIDTH;
    }

    /** Where a row ends: before the scroll bar. */
    public int rowRight() {
        return scrollX() - 2;
    }

    public double maxScroll() {
        return Math.max(0, rows * PITCH - viewport());
    }

    public int rowY(int row, double scroll) {
        return listTop() + row * PITCH - (int) Math.round(scroll);
    }

    public int row(double mouseX, double mouseY, double scroll) {
        if (mouseX < listX() || mouseX >= rowRight() || mouseY < listTop() || mouseY >= listBottom()) {
            return -1;
        }
        int row = (int) Math.floor((mouseY - listTop() + Math.round(scroll)) / PITCH);
        return row >= 0 && row < rows ? row : -1;
    }

    /** Over a row's star, at its left. */
    public boolean overStar(double mouseX) {
        return mouseX >= listX() && mouseX < listX() + STAR;
    }

    /** Over the rename pen at a row's right end. */
    public boolean overPen(double mouseX) {
        return mouseX >= rowRight() - PEN && mouseX < rowRight();
    }

    public double reveal(int row, double scroll) {
        if (row < 0 || row >= rows) {
            return scroll;
        }
        double to = scroll;
        if (row * PITCH < to) {
            to = row * PITCH;
        }
        else if ((row + 1) * PITCH > to + viewport()) {
            to = (row + 1) * PITCH - viewport();
        }
        return Math.max(0, Math.min(maxScroll(), to));
    }

    /** The row itself while it is wholly in sight at this scroll, else the nearest row that is; -1 for none. */
    public int inView(int row, double scroll) {
        if (row < 0 || rows == 0) {
            return -1;
        }
        long top = Math.round(scroll);
        int first = (int) ((top + PITCH - 1) / PITCH);
        int last = (int) Math.min(rows, (top + viewport()) / PITCH) - 1;
        return first > last ? -1 : Math.max(first, Math.min(last, row));
    }

    /** The rename window, centred, the smallest Hamon window's width. */
    public static Box renameWindow(int screenWidth, int screenHeight) {
        return new Box((screenWidth - RENAME_WIDTH) / 2, (screenHeight - RENAME_HEIGHT) / 2, RENAME_WIDTH, RENAME_HEIGHT);
    }
}
