package rotp.addons.khnum.client;

import java.util.List;

import javax.annotation.Nullable;

/**
 * Where the disguise picker's slots go, as 1.16 laid them: fmcui_bg.png's 24 pixel slots one pixel apart, centred, as
 * many to a row as the width takes (8 to 16, fewer when there are fewer choices), each mod's choices under a heading.
 * A taller screen shows more rows; past that the grid scrolls by pixels.
 *
 * @param groups how many choices each group has, in the order they are drawn
 */
public record DisguiseGrid(int width, int top, int bottom, List<Integer> groups, boolean headings, int columns) {
    public static final int SLOT = 24;
    public static final int PITCH = 25;
    public static final int HEADING = 13;
    public static final int GROUP_GAP = 3;
    public static final int MIN_COLUMNS = 8;
    public static final int MAX_COLUMNS = 16;
    public static final int MARGIN = 80;
    public static final int BAR_GAP = 4;
    public static final int BAR_WIDTH = 6;
    /** The name or search field, the one line under it for a refused name, and the top of the grid under both. */
    public static final int FIELD_Y = 10;
    public static final int FIELD_HEIGHT = 18;
    public static final int REFUSAL_Y = FIELD_Y + FIELD_HEIGHT + 3;
    public static final int REFUSAL_HEIGHT = 9;
    public static final int GRID_TOP = REFUSAL_Y + REFUSAL_HEIGHT + 4;

    /** A slot: its group and its place in that group. */
    public record Slot(int group, int index) {}

    public static DisguiseGrid of(int width, int top, int bottom, List<Integer> groups, boolean headings) {
        int largest = 1;
        for (int size : groups) {
            largest = Math.max(largest, size);
        }
        int fitting = Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS, (width - MARGIN) / PITCH));
        return new DisguiseGrid(width, top, bottom, List.copyOf(groups), headings, Math.min(fitting, largest));
    }

    public int gridWidth() {
        return columns * PITCH - 1;
    }

    public int left() {
        return (width - gridWidth()) / 2;
    }

    public int viewport() {
        return Math.max(0, bottom - top);
    }

    public int barX() {
        return Math.min(width - BAR_WIDTH - 1, left() + gridWidth() + BAR_GAP);
    }

    public int rows(int group) {
        return (groups.get(group) + columns - 1) / columns;
    }

    /** How far below the grid's top a group begins, unscrolled: its heading, or its first row when it has none. */
    public int groupStart(int group) {
        int y = 0;
        for (int earlier = 0; earlier < group; earlier++) {
            y += span(earlier) + GROUP_GAP;
        }
        return y;
    }

    public int contentHeight() {
        return groups.isEmpty() ? 0 : groupStart(groups.size() - 1) + span(groups.size() - 1) - 1;
    }

    public int maxScroll() {
        return Math.max(0, contentHeight() - viewport());
    }

    public int headingY(int group, int scroll) {
        return top + groupStart(group) - scroll;
    }

    public int slotX(int index) {
        return left() + index % columns * PITCH;
    }

    public int slotY(int group, int index, int scroll) {
        return top + groupStart(group) + (headings ? HEADING : 0) + index / columns * PITCH - scroll;
    }

    /** The slot under the mouse; none over a heading, a gap between slots or outside the shown part of the grid. */
    @Nullable
    public Slot at(double mouseX, double mouseY, int scroll) {
        if (mouseX < left() || mouseX >= left() + gridWidth() || mouseY < top || mouseY >= bottom) {
            return null;
        }
        int x = (int) Math.floor(mouseX) - left();
        if (x % PITCH >= SLOT) {
            return null;
        }
        int y = (int) Math.floor(mouseY) - top + scroll;
        int first = headings ? HEADING : 0;
        for (int group = 0; group < groups.size(); group++) {
            int below = y - first;
            if (below < 0) {
                return null;
            }
            if (below < rows(group) * PITCH) {
                int index = below / PITCH * columns + x / PITCH;
                return below % PITCH < SLOT && index < groups.get(group) ? new Slot(group, index) : null;
            }
            first += span(group) + GROUP_GAP;
        }
        return null;
    }

    /**
     * The slot the arrow keys light next. Across walks the choices in their order, on into the next group; down keeps the
     * column into the next row, or the next group's first row, a shorter row giving its last slot. With none lit the
     * first lights; none when there is no choice.
     */
    @Nullable
    public Slot step(@Nullable Slot from, int across, int down) {
        if (groups.isEmpty()) {
            return null;
        }
        if (from == null) {
            return new Slot(0, 0);
        }
        int group = from.group();
        if (across != 0) {
            int index = from.index() + across;
            while (index < 0 && group > 0) {
                group--;
                index += groups.get(group);
            }
            while (index >= groups.get(group) && group < groups.size() - 1) {
                index -= groups.get(group);
                group++;
            }
            return new Slot(group, Math.max(0, Math.min(index, groups.get(group) - 1)));
        }
        int column = from.index() % columns;
        int row = from.index() / columns + down;
        if (row < 0) {
            if (group == 0) {
                return from;
            }
            group--;
            row = rows(group) - 1;
        }
        else if (row >= rows(group)) {
            if (group == groups.size() - 1) {
                return from;
            }
            group++;
            row = 0;
        }
        return new Slot(group, Math.min(row * columns + column, groups.get(group) - 1));
    }

    /** The scroll that shows the slot whole, with its group's heading when it is in the group's first row. */
    public int reveal(Slot slot, int scroll) {
        int y = slotY(slot.group(), slot.index(), 0) - top;
        int from = headings && slot.index() < columns ? y - HEADING : y;
        int shown = from < scroll ? from : Math.max(scroll, y + SLOT - viewport());
        return Math.max(0, Math.min(shown, maxScroll()));
    }

    /** The slot's place among all the choices, counted from one, as the narrator says it. */
    public int position(Slot slot) {
        int place = slot.index() + 1;
        for (int earlier = 0; earlier < slot.group(); earlier++) {
            place += groups.get(earlier);
        }
        return place;
    }

    private int span(int group) {
        return (headings ? HEADING : 0) + rows(group) * PITCH;
    }
}
