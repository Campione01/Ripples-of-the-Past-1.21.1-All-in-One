package rotp.addons.twoh.client.overwrite.page;

/** Choices side by side that go on in the next line where the column ends, so that every one can be seen and taken. */
final class ChipRows {
    static final int GAP = 2;

    private ChipRows() {}

    /**
     * The places of chips of these widths in the column at {@code x} of width {@code w}, after a heading of
     * {@code headW}: x, y from the first line's top, width; behind the last chip an entry that holds the height as its y.
     */
    static int[][] place(int[] widths, int x, int w, int headW, int chipH) {
        int[][] out = new int[widths.length + 1][];
        int left = x + headW;
        int cx = left;
        int cy = 0;
        for (int i = 0; i < widths.length; i++) {
            if (cx + widths[i] > x + w && cx > left) {
                cx = left;
                cy += chipH + GAP;
            }
            out[i] = new int[] {cx, cy, widths[i]};
            cx += widths[i] + GAP;
        }
        out[widths.length] = new int[] {0, widths.length == 0 ? 0 : cy + chipH, 0};
        return out;
    }

    /** The height of all the lines. */
    static int height(int[][] placed) {
        return placed[placed.length - 1][1];
    }
}
