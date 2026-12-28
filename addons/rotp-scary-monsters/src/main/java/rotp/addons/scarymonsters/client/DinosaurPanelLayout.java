package rotp.addons.scarymonsters.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the parts of Scary's two panels go in the Hamon window (330 x 290 where there is room, never under 1.16's
 * 230 x 227), apart from their screens so they can be checked without a game.
 */
public final class DinosaurPanelLayout {
    public static final int PITCH = HamonLayout.SLOT_PITCH;
    public static final int SLOT = HamonLayout.SLOT;
    /** A size class's heading line over its slots. */
    public static final int HEADING = 12;
    public static final int CONTROL = 20;
    public static final int GAP = 4;
    /** The first control's top, and the room under the last one, inside the window. */
    public static final int TOP = 4;
    public static final int BOTTOM = 6;
    /** Dinosaur Orders: a dinosaur's row, its 18 pixel model and a pixel over and under it. */
    public static final int ROW = 20;
    public static final int ORDER_COLUMNS = 3;
    public static final int ORDER_ROWS = 4;
    /** The Tools tab's note under its list: two lines at most. */
    public static final int NOTE_LINES = 2;

    private DinosaurPanelLayout() {}

    /** A right-side tab as the core JoJo menu places it: its inner 4 under the window's right edge. */
    public static int rightTabX(Box window) {
        return window.right() - 4;
    }

    public static int rightTabY(Box window, int index) {
        return window.y() + index * HamonLayout.TAB_HEIGHT;
    }

    /** The right-side tab of {@code count} under the mouse, where the core JoJo menu finds it, or -1. */
    public static int rightTabAt(Box window, int count, double mouseX, double mouseY) {
        if (mouseY < window.y() || mouseX <= window.right() || mouseX > window.right() + HamonLayout.TAB_LENGTH) return -1;
        int index = (int) ((mouseY - window.y()) / HamonLayout.TAB_HEIGHT);
        return index < count ? index : -1;
    }

    /**
     * Choose Dinosaur: the part buttons on the top line, the slots of the size classes under it with their bar, the
     * search on the bottom line; the rows as wide as the slots and their bar, centred.
     */
    public record Picker(Box window, Box inside, int left, int width, int partsY, int gridLeft, int gridTop,
            int gridBottom, int columns, int scrollX, int searchY) {
        public static Picker forScreen(int screenWidth, int screenHeight) {
            Box window = HamonLayout.window(screenWidth, screenHeight);
            Box inside = window.inside();
            int columns = Math.max(3, (inside.width() - 24) / PITCH);
            int gridWidth = columns * PITCH - 2;
            int block = gridWidth + GAP + HamonLayout.SCROLL_BAR_WIDTH;
            int left = inside.x() + (inside.width() - block) / 2;
            int partsY = inside.y() + TOP;
            int searchY = inside.bottom() - BOTTOM - CONTROL;
            return new Picker(window, inside, left, block, partsY, left, partsY + CONTROL + GAP, searchY - GAP, columns,
                    left + gridWidth + GAP, searchY);
        }

        public int gridWidth() {
            return columns * PITCH - 2;
        }

        public int viewport() {
            return gridBottom - gridTop;
        }

        /** Part button {@code index} of three after the parts' label, {@code label} wide: they share the rest of the top line. */
        public int partX(int label, int index) {
            return left + label + index * ((width - label + GAP) / 3);
        }

        public int partWidth(int label, int index) {
            int each = (width - label + GAP) / 3;
            return index == 2 ? width - label - 2 * each : each - GAP;
        }

        /** The parts' label: its words and a gap, at most a quarter of the line. */
        public int partsLabel(int textWidth) {
            return Math.min(textWidth + 8, width / 4);
        }
    }

    /**
     * Dinosaur Orders: the search on the top line, the dinosaurs' rows with their bar, a line for the aim hint or a refusal,
     * then the order buttons, {@link #ORDER_COLUMNS} a row, and the last row's four (stance, all, none, refresh).
     */
    public record Orders(Box window, Box inside, int left, int width, int searchY, int listTop, int listBottom,
            int scrollX, int statusY, int buttonsTop) {
        public static Orders forScreen(int screenWidth, int screenHeight) {
            Box window = HamonLayout.window(screenWidth, screenHeight);
            Box inside = window.inside();
            int left = inside.x() + 8;
            int width = inside.width() - 16;
            int searchY = inside.y() + TOP;
            int buttonsTop = inside.bottom() - BOTTOM - ORDER_ROWS * CONTROL - (ORDER_ROWS - 1) * GAP;
            int statusY = buttonsTop - GAP - 9;
            return new Orders(window, inside, left, width, searchY, searchY + CONTROL + GAP, statusY - GAP,
                    left + width - HamonLayout.SCROLL_BAR_WIDTH, statusY, buttonsTop);
        }

        public int viewport() {
            return listBottom - listTop;
        }

        /** The rows' right end, before their bar. */
        public int rowRight() {
            return scrollX - 2;
        }

        public int buttonWidth() {
            return (width - (ORDER_COLUMNS - 1) * GAP) / ORDER_COLUMNS;
        }

        public int buttonX(int index) {
            return left + (index % ORDER_COLUMNS) * (buttonWidth() + GAP);
        }

        public int buttonY(int index) {
            return buttonsTop + (index / ORDER_COLUMNS) * (CONTROL + GAP);
        }

        /** The last row: four buttons a quarter wide each. */
        public int quarter() {
            return (width - 3 * GAP) / 4;
        }

        public int lastRowY() {
            return buttonsTop + (ORDER_ROWS - 1) * (CONTROL + GAP);
        }
    }

    /**
     * The Tools tab: the count line, the search (shown only for a long list), the list, the note or the server's answer
     * under it, and Refresh at the bottom right.
     */
    public record Tools(Box window, Box inside, int left, int width, int headerY, int searchY, int listTopPlain,
            int listTopSearch, int listBottom, int noteY, int refreshY) {
        public static Tools forScreen(int screenWidth, int screenHeight) {
            Box window = HamonLayout.window(screenWidth, screenHeight);
            Box inside = window.inside();
            int left = inside.x() + 8;
            int width = inside.width() - 16;
            int headerY = inside.y() + TOP + 1;
            int searchY = headerY + 9 + GAP;
            int refreshY = inside.bottom() - BOTTOM - CONTROL;
            int noteY = refreshY - GAP - NOTE_LINES * 10;
            return new Tools(window, inside, left, width, headerY, searchY, searchY, searchY + CONTROL + GAP, noteY - GAP,
                    noteY, refreshY);
        }
    }
}
