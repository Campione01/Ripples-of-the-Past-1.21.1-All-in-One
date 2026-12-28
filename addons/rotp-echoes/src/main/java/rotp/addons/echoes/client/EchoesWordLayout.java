package rotp.addons.echoes.client;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * ACT2's words in the Hamon window, kept free of game classes: a column per kind, its name on top, its words in rows
 * under it; the rows as tall as the longest column lets the window hold, 12 to 20.
 */
public final class EchoesWordLayout {
    public static final int PAD = 4;
    public static final int HEADING_Y = 5;
    public static final int FIRST_ROW = 18;
    public static final int MIN_PITCH = 12;
    public static final int MAX_PITCH = 20;

    private final Box window;
    private final Box inside;
    private final int[] counts;
    private final int pitch;

    private EchoesWordLayout(Box window, int[] counts) {
        this.window = window;
        this.inside = window.inside();
        this.counts = counts.clone();
        int longest = 1;
        for (int count : counts) {
            longest = Math.max(longest, count);
        }
        this.pitch = Math.max(MIN_PITCH, Math.min(MAX_PITCH, (inside.height() - FIRST_ROW - PAD) / longest));
    }

    /** {@code counts}: how many words each column holds. */
    public static EchoesWordLayout of(int screenWidth, int screenHeight, int[] counts) {
        return new EchoesWordLayout(HamonLayout.window(screenWidth, screenHeight), counts);
    }

    public Box window() {
        return window;
    }

    public Box inside() {
        return inside;
    }

    public int columns() {
        return counts.length;
    }

    public int count(int column) {
        return counts[column];
    }

    public int pitch() {
        return pitch;
    }

    public int columnWidth() {
        return counts.length == 0 ? 0 : (inside.width() - 2 * PAD) / counts.length;
    }

    public int columnX(int column) {
        return inside.x() + PAD + column * columnWidth();
    }

    public int headingY() {
        return inside.y() + HEADING_Y;
    }

    public int rowY(int row) {
        return inside.y() + FIRST_ROW + row * pitch;
    }

    /** A word's box: its column less a pixel each side, its row less the gap under it. */
    public int boxX(int column) {
        return columnX(column) + 1;
    }

    public int boxWidth() {
        return columnWidth() - 2;
    }

    public int boxHeight() {
        return pitch - 2;
    }

    public int textY(int row) {
        return rowY(row) + (boxHeight() - 8) / 2;
    }

    /** The column and row of the word under the mouse, or null. */
    public int[] at(double mouseX, double mouseY) {
        if (columnWidth() <= 0 || mouseX < columnX(0) || mouseY < rowY(0)) {
            return null;
        }
        int column = (int) Math.floor((mouseX - columnX(0)) / columnWidth());
        int row = (int) Math.floor((mouseY - rowY(0)) / pitch);
        if (column >= counts.length || row >= counts[column] || mouseX >= boxX(column) + boxWidth()
                || mouseX < boxX(column) || mouseY >= rowY(row) + boxHeight()) {
            return null;
        }
        return new int[] {column, row};
    }
}
