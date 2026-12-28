package rotp.addons.tomboftheboom.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the disguise picker puts its parts in the 1.16 Hamon window (330 x 290 where there is room, never under
 * 230 x 227), in GUI pixels: the search on top, the players' faces in one or two columns of slots with their bar, and the
 * name field with Use and Drop at the foot. Where the name field would be too narrow, Drop goes up beside the search. No
 * game classes, so a plain test reads it.
 */
public record DisguiseLayout(Rect window, Rect inside, Rect search, Rect list, Rect name, Rect use, Rect drop, int columns) {
    public static final int PITCH = HamonLayout.SLOT_PITCH;
    public static final int SLOT = HamonLayout.SLOT;
    public static final int FACE = 16;
    public static final int SIDE = 8;
    public static final int TOP = 6;
    public static final int BOTTOM = 6;
    public static final int GAP = 4;
    public static final int COLUMN_GAP = 8;
    public static final int CONTROL = 20;
    /** Where a player's name starts, after the slot. */
    public static final int TEXT_X = SLOT + GAP;
    /** The least the name field keeps: sixteen letters of a player name and the field's own margins. */
    public static final int NAME_MIN = 100;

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

        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        static Rect of(Box box) {
            return new Rect(box.x(), box.y(), box.width(), box.height());
        }
    }

    /**
     * {@code widestName}: the widest player name in the game's font; {@code useWidth} and {@code dropWidth}: the two
     * buttons' widths. Two columns when every name fits beside its slot in half the row; one otherwise.
     */
    public static DisguiseLayout of(int screenWidth, int screenHeight, int widestName, int useWidth, int dropWidth) {
        Box window = HamonLayout.window(screenWidth, screenHeight);
        Rect inside = Rect.of(window.inside());
        int left = inside.x + SIDE;
        int width = inside.w - 2 * SIDE;
        int right = left + width;
        int top = inside.y + TOP;
        int footY = inside.bottom() - BOTTOM - CONTROL;
        boolean dropBesideName = width - useWidth - dropWidth - 2 * GAP >= NAME_MIN;
        Rect drop = dropBesideName ? new Rect(right - dropWidth, footY, dropWidth, CONTROL)
                : new Rect(right - dropWidth, top, dropWidth, CONTROL);
        int useX = (dropBesideName ? drop.x - GAP : right) - useWidth;
        Rect use = new Rect(useX, footY, useWidth, CONTROL);
        Rect name = new Rect(left, footY, useX - GAP - left, CONTROL);
        Rect search = new Rect(left, top, dropBesideName ? width : drop.x - GAP - left, CONTROL);
        int listY = search.bottom() + GAP;
        int room = footY - GAP - listY;
        // a sliver of a slot under the last whole one reads as a stray line, so it goes to the gap above the foot
        int rest = (room + PITCH - SLOT) % PITCH;
        Rect list = new Rect(left, listY, width, rest <= SLOT / 2 ? room - rest : room);
        int rowWidth = width - HamonLayout.SCROLL_BAR_WIDTH - 2;
        int columns = (rowWidth - COLUMN_GAP) / 2 - TEXT_X >= widestName ? 2 : 1;
        return new DisguiseLayout(Rect.of(window), inside, search, list, name, use, drop, columns);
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

    /** The left of player {@code index}'s slot. */
    public int cellX(int index) {
        return list.x + index % columns * (columnWidth() + COLUMN_GAP);
    }

    /** The top of player {@code index}'s slot with the list scrolled {@code scroll}. */
    public int cellY(int index, double scroll) {
        return list.y + index / columns * PITCH - (int) Math.round(scroll);
    }

    /** The room a player's name has. */
    public int textWidth() {
        return columnWidth() - TEXT_X;
    }

    public int viewport() {
        return list.h;
    }

    public double maxScroll(int count) {
        return Math.max(0, (count + columns - 1) / columns * PITCH - (PITCH - SLOT) - viewport());
    }

    /** The player of {@code count} under the mouse with the list scrolled {@code scroll}, or -1. */
    public int indexAt(double mouseX, double mouseY, double scroll, int count) {
        if (mouseX < list.x || mouseX >= rowRight() || mouseY < list.y || mouseY >= list.bottom()) return -1;
        int column = (int) ((mouseX - list.x) / (columnWidth() + COLUMN_GAP));
        if (column >= columns || mouseX >= list.x + column * (columnWidth() + COLUMN_GAP) + columnWidth()) return -1;
        int line = (int) Math.floor((mouseY - list.y + scroll) / PITCH);
        int index = line * columns + column;
        return line >= 0 && index < count ? index : -1;
    }

    /** The clear cross at the search field's end, 8 x 7. */
    public int clearX() {
        return search.right() - 12;
    }
}
