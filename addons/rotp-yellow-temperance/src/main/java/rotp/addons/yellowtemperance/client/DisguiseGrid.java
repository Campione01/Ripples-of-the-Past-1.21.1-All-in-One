package rotp.addons.yellowtemperance.client;

import java.util.List;
import java.util.function.BiConsumer;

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

    @FunctionalInterface
    interface SlotVisitor {
        void draw(int group, int index, int y);
    }

    void visitVisible(int scroll, BiConsumer<Integer, Integer> heading, SlotVisitor slot) {
        int y = top - scroll;
        for (int group = 0; group < groups.size() && y < bottom; group++) {
            if (headings) {
                if (y + HEADING > top) {
                    heading.accept(group, y);
                }
                y += HEADING;
            }
            int rows = rows(group);
            int first = Math.max(0, (top - y + PITCH - SLOT) / PITCH);
            for (int row = first; row < rows && y + row * PITCH < bottom; row++) {
                int end = Math.min(groups.get(group), (row + 1) * columns);
                for (int index = row * columns; index < end; index++) {
                    slot.draw(group, index, y + row * PITCH);
                }
            }
            y += rows * PITCH + GROUP_GAP;
        }
    }

    Slot last() {
        int group = groups.size() - 1;
        return new Slot(group, groups.get(group) - 1);
    }

    Slot move(Slot from, int horizontal, int vertical) {
        int group = from.group();
        if (horizontal != 0) {
            int index = from.index() + horizontal;
            if (index < 0) {
                return group == 0 ? from : new Slot(group - 1, groups.get(group - 1) - 1);
            }
            if (index >= groups.get(group)) {
                return group + 1 == groups.size() ? from : new Slot(group + 1, 0);
            }
            return new Slot(group, index);
        }
        int row = from.index() / columns + vertical;
        while (row < 0 && group > 0) {
            row += rows(--group);
        }
        while (row >= rows(group) && group + 1 < groups.size()) {
            row -= rows(group++);
        }
        row = Math.clamp(row, 0, rows(group) - 1);
        return new Slot(group, Math.min(groups.get(group) - 1, row * columns + from.index() % columns));
    }

    int reveal(Slot cursor, int scroll) {
        int y = slotY(cursor.group(), cursor.index(), scroll);
        return scroll + (y < top ? y - top : Math.max(0, y + SLOT - bottom));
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
        int start = 0;
        for (int group = 0; group < groups.size(); group++) {
            int first = start + (headings ? HEADING : 0);
            int below = y - first;
            if (below < 0) {
                return null;
            }
            if (below < rows(group) * PITCH) {
                int index = below / PITCH * columns + x / PITCH;
                return below % PITCH < SLOT && index < groups.get(group) ? new Slot(group, index) : null;
            }
            start += span(group) + GROUP_GAP;
        }
        return null;
    }

    private int span(int group) {
        return (headings ? HEADING : 0) + rows(group) * PITCH;
    }
}
