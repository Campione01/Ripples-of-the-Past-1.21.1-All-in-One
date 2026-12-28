package rotp.addons.whitesnake.client;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

/**
 * Where the disguise picker's slots go, as 1.16 laid them: fmcui_bg.png's 24 pixel slots one pixel apart, centred, as
 * many to a row as the width takes (8 to 16, fewer when there are fewer choices), each mod's choices under a heading.
 * A taller screen shows more rows; past that the grid scrolls by pixels.
 *
 * @param groups how many choices each group has, in the order they are drawn
 */
public record DisguiseGrid(int width, int top, int bottom, List<Integer> groups, boolean headings, int columns,
        List<Integer> starts) {
    public DisguiseGrid(int width, int top, int bottom, List<Integer> groups, boolean headings, int columns) {
        this(width, top, bottom, List.copyOf(groups), headings, columns, offsets(groups, headings, columns));
    }

    private static List<Integer> offsets(List<Integer> groups, boolean headings, int columns) {
        List<Integer> starts = new ArrayList<>(groups.size());
        int y = 0;
        for (int size : groups) {
            starts.add(y);
            y += (headings ? HEADING : 0) + (size + columns - 1) / columns * PITCH + GROUP_GAP;
        }
        return List.copyOf(starts);
    }

    public static final int SLOT = 24;
    public static final int PITCH = 25;
    public static final int HEADING = 13;
    public static final int GROUP_GAP = 3;
    public static final int MIN_COLUMNS = 8;
    public static final int MAX_COLUMNS = 16;
    public static final int MARGIN = 80;
    public static final int BAR_GAP = 4;
    public static final int BAR_WIDTH = 6;

    /** A slot: its group and its place in that group. */
    public record Slot(int group, int index) {}

    public static DisguiseGrid of(int width, int top, int bottom, List<Integer> groups, boolean headings) {
        int largest = 1;
        for (int size : groups) {
            largest = Math.max(largest, size);
        }
        int fitting = Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS, (width - MARGIN) / PITCH));
        return new DisguiseGrid(width, top, bottom, groups, headings, Math.min(fitting, largest));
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
        return starts.get(group);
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
        for (int group = 0; group < groups.size(); group++) {
            int first = groupStart(group) + (headings ? HEADING : 0);
            int below = y - first;
            if (below < 0) {
                return null;
            }
            if (below < rows(group) * PITCH) {
                int index = below / PITCH * columns + x / PITCH;
                return below % PITCH < SLOT && index < groups.get(group) ? new Slot(group, index) : null;
            }
        }
        return null;
    }

    Slot move(Slot from, int dx, int dy) {
        int group = from.group();
        int index = from.index();
        if (dy == 0) {
            int next = index + dx;
            if (next < 0) return group == 0 ? from : new Slot(group - 1, groups.get(group - 1) - 1);
            if (next >= groups.get(group)) return group + 1 == groups.size() ? from : new Slot(group + 1, 0);
            return new Slot(group, next);
        }
        int row = index / columns + dy;
        if (row < 0) {
            if (group == 0) return from;
            row = rows(--group) - 1;
        }
        else if (row >= rows(group)) {
            if (group + 1 == groups.size()) return from;
            group++;
            row = 0;
        }
        return new Slot(group, Math.min(groups.get(group) - 1, row * columns + index % columns));
    }

    int reveal(Slot cursor, int scroll) {
        int y = slotY(cursor.group(), cursor.index(), scroll);
        if (y < top) return scroll + y - top;
        return Math.min(maxScroll(), scroll + Math.max(0, y + SLOT - bottom));
    }

    private int span(int group) {
        return (headings ? HEADING : 0) + rows(group) * PITCH;
    }
}
