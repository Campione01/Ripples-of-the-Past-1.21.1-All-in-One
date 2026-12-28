package rotp.addons.bdth.client;

import java.util.ArrayList;
import java.util.List;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the ghost computer puts its parts in the 1.16 Hamon window (330 x 290 where there is room, never under
 * 230 x 227), in GUI pixels: the command buttons along the top in a grid of equal buttons, as few rows as their words
 * allow, the screen of answers or the structure buttons with its bar, and the prompt at the foot. The structure buttons
 * span the screen's width, or leave the bar its room when they scroll. No game classes, so the contract runs it without
 * the game.
 */
public record GhostComputerLayout(Rect window, Rect inside, List<Rect> commands, int commandColumns, Rect area, Rect field,
        int promptX, int pickColumns, int pickRoom, int structures) {
    public static final int SIDE = 8;
    public static final int TOP = 6;
    public static final int BOTTOM = 6;
    public static final int GAP = 4;
    /** Between the buttons above and the prompt below and the screen of answers. */
    public static final int AREA_GAP = 6;
    public static final int CONTROL = 20;
    public static final int LINE = 10;
    /** The least room around a command's word on its button. */
    public static final int LABEL_ROOM = 8;
    public static final int MAX_PICK_COLUMNS = 4;

    public record Rect(int x, int y, int w, int h) {
        public boolean inside(Rect outer) {
            return x >= outer.x && y >= outer.y && x + w <= outer.x + outer.w && y + h <= outer.y + outer.h;
        }

        public boolean overlaps(Rect other) {
            return x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h;
        }

        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }

        static Rect of(Box box) {
            return new Rect(box.x(), box.y(), box.width(), box.height());
        }
    }

    /**
     * {@code widestCommand}: the widest command word; {@code commands}: how many there are; {@code promptWidth}: the
     * room of the "&gt;" before the field; {@code widestStructure}: the widest structure button; {@code structures}: how
     * many there are.
     */
    public static GhostComputerLayout of(int screenWidth, int screenHeight, int widestCommand, int commands,
            int promptWidth, int widestStructure, int structures) {
        Box window = HamonLayout.window(screenWidth, screenHeight);
        Rect inside = Rect.of(window.inside());
        int left = inside.x + SIDE;
        int width = inside.w - 2 * SIDE;
        int columns = commandColumns(width, widestCommand, commands);
        int top = inside.y + TOP;
        List<Rect> buttons = new ArrayList<>();
        for (int i = 0; i < commands; i++) {
            int column = i % columns;
            int x = left + column * (width + GAP) / columns;
            int next = left + (column + 1) * (width + GAP) / columns;
            buttons.add(new Rect(x, top + i / columns * (CONTROL + GAP), next - GAP - x, CONTROL));
        }
        int rows = Math.max(1, (commands + columns - 1) / columns);
        int areaTop = top + rows * (CONTROL + GAP) - GAP + AREA_GAP;
        int fieldY = inside.bottom() - BOTTOM - CONTROL;
        Rect area = new Rect(left, areaTop, width, fieldY - AREA_GAP - areaTop);
        Rect field = new Rect(left + promptWidth, fieldY, width - promptWidth, CONTROL);
        int pick = pickColumns(width, widestStructure);
        int pickRoom = width;
        if (pickHeight(structures, pick) > area.h) {
            pickRoom = width - HamonLayout.SCROLL_BAR_WIDTH - 2;
            pick = pickColumns(pickRoom, widestStructure);
        }
        return new GhostComputerLayout(Rect.of(window), inside, List.copyOf(buttons), columns, area, field, left, pick,
                pickRoom, structures);
    }

    static int pickColumns(int room, int widestStructure) {
        return Math.max(1, Math.min(MAX_PICK_COLUMNS, (room + GAP) / (Math.min(widestStructure, room) + GAP)));
    }

    static int pickHeight(int structures, int columns) {
        return (structures + columns - 1) / columns * (CONTROL + GAP) - GAP;
    }

    // as few rows as let every word sit on its button with room around it, the buttons spread evenly over them
    static int commandColumns(int width, int widestCommand, int commands) {
        for (int rows = 1; rows < commands; rows++) {
            int columns = (commands + rows - 1) / rows;
            if ((width - (columns - 1) * GAP) / columns >= widestCommand + LABEL_ROOM) {
                return columns;
            }
        }
        return 1;
    }

    /** The bar's left edge, at the screen's right. */
    public int scrollX() {
        return area.right() - HamonLayout.SCROLL_BAR_WIDTH;
    }

    /** Where the answers end, before the bar. */
    public int textRight() {
        return scrollX() - 2;
    }

    public int textWidth() {
        return textRight() - area.x;
    }

    public double maxLogScroll(int rows) {
        return Math.max(0, rows * LINE - area.h);
    }

    public int pickX(int index) {
        return area.x + index % pickColumns * (pickRoom + GAP) / pickColumns;
    }

    public int pickWidth(int index) {
        return area.x + (index % pickColumns + 1) * (pickRoom + GAP) / pickColumns - GAP - pickX(index);
    }

    public int pickY(int index, double scroll) {
        return area.y + index / pickColumns * (CONTROL + GAP) - (int) scroll;
    }

    public double maxPickScroll() {
        return Math.max(0, pickHeight(structures, pickColumns) - area.h);
    }

    /** Whether a structure button at {@code y} shows whole on the screen. */
    public boolean pickShown(int y) {
        return y >= area.y && y + CONTROL <= area.bottom();
    }
}
