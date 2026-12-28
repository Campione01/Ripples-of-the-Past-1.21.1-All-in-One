package rotp.addons.heavensdoor.client;

/**
 * The book's live time and the player picker's grid, as 1.16's Heaven's Door laid it out: 24-pixel head buttons, nine
 * to a row, 4 pixels apart, centred on the screen with the title over them. A taller screen shows more rows; past that
 * the grid scrolls.
 */
public final class HeavensDoorPickerMath {
    public static final int CELL = 24;
    public static final int GAP = 4;
    public static final int PITCH = CELL + GAP;
    public static final int COLUMNS = 9;
    public static final int GRID_WIDTH = COLUMNS * PITCH - GAP;
    /** Room kept over and under the grid, for the title above it. */
    public static final int MARGIN = 40;
    public static final int TITLE_ABOVE = 18;
    public static final int BAR_GAP = 6;
    public static final int BAR_WIDTH = 6;

    private HeavensDoorPickerMath() {}

    /** Where the grid of {@code count} heads goes on a screen this big. */
    public record Grid(int width, int height, int count) {
        public int rows() {
            return (count + COLUMNS - 1) / COLUMNS;
        }

        /** The rows the screen has room for: fourteen at 480 high. */
        public int fittingRows() {
            return Math.max(1, (height - 2 * MARGIN) / PITCH);
        }

        public int shownRows() {
            return Math.max(1, Math.min(rows(), fittingRows()));
        }

        public int x() {
            return (width - GRID_WIDTH) / 2;
        }

        public int y() {
            return (height - shownRows() * PITCH) / 2;
        }

        public int titleY() {
            return y() - TITLE_ABOVE;
        }

        /** The height the rows in sight take. */
        public int viewport() {
            return shownRows() * PITCH - GAP;
        }

        public int contentHeight() {
            return Math.max(0, rows() * PITCH - GAP);
        }

        public int maxScroll() {
            return Math.max(0, contentHeight() - viewport());
        }

        public int barX() {
            return x() + GRID_WIDTH + BAR_GAP;
        }

        public int cellX(int index) {
            return x() + index % COLUMNS * PITCH;
        }

        /** The head's top with the grid scrolled down by {@code scroll} pixels. */
        public int cellY(int index, double scroll) {
            return y() + index / COLUMNS * PITCH - (int) Math.round(scroll);
        }

        /** Whether the head at {@code index} is in sight, whole or in part, scrolled by {@code scroll}. */
        public boolean shows(int index, double scroll) {
            int top = cellY(index, scroll);
            return index >= 0 && index < count && top + CELL > y() && top < y() + viewport();
        }

        /** The scroll that brings the head at {@code index} wholly into sight, moving the grid as little as it can. */
        public double reveal(int index, double scroll) {
            if (index < 0 || index >= count) {
                return scroll;
            }
            int top = index / COLUMNS * PITCH;
            long shown = Math.round(scroll);
            if (top < shown) {
                return top;
            }
            if (top + CELL > shown + viewport()) {
                return Math.min(maxScroll(), top + CELL - viewport());
            }
            return scroll;
        }

        /** The head under the point, or -1. */
        public int indexAt(double mouseX, double mouseY, double scroll) {
            if (mouseX < x() || mouseX >= x() + GRID_WIDTH || mouseY < y() || mouseY >= y() + viewport()) {
                return -1;
            }
            int column = (int) Math.floor((mouseX - x()) / PITCH);
            double inRow = mouseY - y() + Math.round(scroll);
            int row = (int) Math.floor(inRow / PITCH);
            if (mouseX - x() - column * PITCH >= CELL || inRow - row * PITCH >= CELL) {
                return -1;
            }
            int index = row * COLUMNS + column;
            return index < count ? index : -1;
        }
    }

    /**
     * The head the arrow keys move the focus to, {@code across} heads along or {@code down} rows down: the first head
     * while none has the focus, the last one when the row below is shorter, the same one at the grid's edge; -1 with no
     * heads.
     */
    public static int step(int focus, int across, int down, int count) {
        if (count <= 0) {
            return -1;
        }
        if (focus < 0 || focus >= count) {
            return 0;
        }
        if (down > 0) {
            if (focus + COLUMNS < count) {
                return focus + COLUMNS;
            }
            return focus / COLUMNS < (count - 1) / COLUMNS ? count - 1 : focus;
        }
        if (down < 0) {
            return focus >= COLUMNS ? focus - COLUMNS : focus;
        }
        return Math.max(0, Math.min(count - 1, focus + across));
    }

    /** The scroll after the wheel turns {@code notches} (up is positive): a row a notch, kept inside the grid. */
    public static double wheel(double scroll, double notches, int maxScroll) {
        return Math.max(0, Math.min(maxScroll, scroll - notches * PITCH));
    }

    /** Whole seconds left, counted down from the snapshot's ticks since the book opened. */
    public static long remainingSeconds(long snapshotTicks, long openedAt, long now) {
        long left = Math.max(0L, snapshotTicks - Math.max(0L, now - openedAt));
        return (left + 19L) / 20L;
    }
}
