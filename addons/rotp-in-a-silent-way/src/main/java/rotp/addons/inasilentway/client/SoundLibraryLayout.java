package rotp.addons.inasilentway.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the Sound Library puts its parts in the 1.16 Hamon window (330 x 290 where there is room, never under
 * 230 x 227), in GUI pixels: the sounds in one or two columns of slots with their bar, and the search on the bottom
 * row. No game classes, so a plain test reads it.
 */
public record SoundLibraryLayout(Rect window, Rect inside, Rect list, Rect search, int columns) {
    public static final int PITCH = HamonLayout.SLOT_PITCH;
    public static final int SLOT = HamonLayout.SLOT;
    public static final int SIDE = 8;
    public static final int TOP = 6;
    public static final int BOTTOM = 6;
    public static final int GAP = 4;
    public static final int COLUMN_GAP = 8;
    public static final int CONTROL = 20;
    /** Where a sound's name and its short line start, after the slot. */
    public static final int TEXT_X = SLOT + GAP;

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

        public Box box() {
            return new Box(x, y, w, h);
        }

        static Rect of(Box box) {
            return new Rect(box.x(), box.y(), box.width(), box.height());
        }
    }

    /**
     * {@code widestText}: the widest name or short line in the game's font. Two columns when it fits beside a slot in
     * half the row; one otherwise.
     */
    public static SoundLibraryLayout of(int screenWidth, int screenHeight, int widestText) {
        Box window = HamonLayout.window(screenWidth, screenHeight);
        Rect inside = Rect.of(window.inside());
        int left = inside.x + SIDE;
        int width = inside.w - 2 * SIDE;
        int searchY = inside.bottom() - BOTTOM - CONTROL;
        int top = inside.y + TOP;
        int room = searchY - GAP - top;
        // a sliver of a slot under the last whole one reads as a stray line, so it goes to the gap above the search
        int rest = (room + PITCH - SLOT) % PITCH;
        Rect list = new Rect(left, top, width, rest <= SLOT / 2 ? room - rest : room);
        Rect search = new Rect(left, searchY, width, CONTROL);
        int rowWidth = width - HamonLayout.SCROLL_BAR_WIDTH - 2;
        int columns = (rowWidth - COLUMN_GAP) / 2 - TEXT_X >= widestText ? 2 : 1;
        return new SoundLibraryLayout(Rect.of(window), inside, list, search, columns);
    }

    /** The bar's left edge, at the list's right. */
    public int scrollX() {
        return list.right() - HamonLayout.SCROLL_BAR_WIDTH;
    }

    /** The rows' right end, before their bar. */
    public int rowRight() {
        return scrollX() - 2;
    }

    public int columnWidth() {
        return (rowRight() - list.x - (columns - 1) * COLUMN_GAP) / columns;
    }

    /** The left of sound {@code index}'s slot. */
    public int cellX(int index) {
        return list.x + index % columns * (columnWidth() + COLUMN_GAP);
    }

    /** The top of sound {@code index}'s slot with the list scrolled {@code scroll}. */
    public int cellY(int index, double scroll) {
        return list.y + index / columns * PITCH - (int) Math.round(scroll);
    }

    /** The room a sound's name and line have. */
    public int textWidth() {
        return columnWidth() - TEXT_X;
    }

    public int viewport() {
        return list.h;
    }

    public double maxScroll(int count) {
        return Math.max(0, (count + columns - 1) / columns * PITCH - (PITCH - SLOT) - viewport());
    }

    /** The sound of {@code count} under the mouse with the list scrolled {@code scroll}, or -1. */
    public int indexAt(double mouseX, double mouseY, double scroll, int count) {
        if (mouseX < list.x || mouseX >= rowRight() || mouseY < list.y || mouseY >= list.bottom()) return -1;
        int column = (int) ((mouseX - list.x) / (columnWidth() + COLUMN_GAP));
        if (column >= columns || mouseX >= list.x + column * (columnWidth() + COLUMN_GAP) + columnWidth()) return -1;
        int line = (int) Math.floor((mouseY - list.y + scroll) / PITCH);
        int index = line * columns + column;
        return line >= 0 && index < count ? index : -1;
    }

    /** The scroll that shows sound {@code index} whole, moving as little as it can from {@code scroll}. */
    public double reveal(int index, double scroll, int count) {
        int top = index / columns * PITCH;
        int bottom = top + SLOT;
        double moved = top < scroll ? top : bottom > scroll + viewport() ? bottom - viewport() : scroll;
        return Math.max(0, Math.min(maxScroll(count), moved));
    }

    /** The clear cross at the search field's end, 8 x 7. */
    public int clearX() {
        return search.right() - 12;
    }
}
