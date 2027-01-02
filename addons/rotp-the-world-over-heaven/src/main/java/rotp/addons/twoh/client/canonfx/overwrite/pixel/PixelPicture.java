package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.Arrays;

/**
 * One picture in whole cells: the colour of each, and the rectangles its filled cells make up. Only those are drawn, for the
 * beacon beam's render type, which the pixel aura has under every shader pack, knows no transparent texel. Written by the
 * worker thread, read by the render thread, never by both at once ({@link PixelWorker}). Pure.
 *
 * <p>Cell (i, j) lies i to the right and j up from the picture's middle, which is the plane's origin.
 */
final class PixelPicture {
    /** No colour of the aura is this: an empty cell. */
    static final int EMPTY = 0;
    /** An empty cell as well, but one that a front has passed: bend_layer.fsh tells the new block from the old one by it. */
    static final int PASSED = 0x00FFFFFF;
    private static final int RECT_NUMBERS = 4;

    final int width;
    final int height;
    /** The cells left of the middle, and below it. */
    final int left;
    final int below;
    /** 0xAABBGGRR as a NativeImage has it, row by row from the lowest. */
    final int[] colours;
    /** {@link #rects} of i0, j0, i1, j1 from the lower left corner, the ends not in them. */
    short[] corners = new short[512 * RECT_NUMBERS];
    int rects;
    /** Which rectangle of the row below begins at a column, for joining. */
    private final int[] open;
    private final int[] next;

    PixelPicture(int width, int height, int below) {
        this.width = width;
        this.height = height;
        this.left = width / 2;
        this.below = below;
        colours = new int[width * height];
        open = new int[width];
        next = new int[width];
    }

    void clear() {
        Arrays.fill(colours, EMPTY);
        rects = 0;
    }

    /** Cells beyond the picture's edge are left out. */
    void set(int i, int j, int abgr) {
        int x = i + left;
        int y = j + below;
        if (x >= 0 && x < width && y >= 0 && y < height) {
            colours[y * width + x] = abgr;
        }
    }

    int get(int i, int j) {
        int x = i + left;
        int y = j + below;
        return x >= 0 && x < width && y >= 0 && y < height ? colours[y * width + x] : EMPTY;
    }

    /** The cell counted from the lower left corner; it must lie in the picture. */
    void put(int x, int y, int abgr) {
        colours[y * width + x] = abgr;
    }

    void close() {
        close(Integer.MAX_VALUE);
    }

    /**
     * Once all cells are set: each row's filled spans, with the same span of the row below as one rectangle.
     *
     * @param tile no rectangle reaches over a multiple of this, for a picture that is made up of several
     */
    void close(int tile) {
        rects = 0;
        Arrays.fill(open, -1);
        for (int y = 0; y < height; y++) {
            Arrays.fill(next, -1);
            if (y % tile == 0) {
                Arrays.fill(open, -1);
            }
            int row = y * width;
            int x = 0;
            while (x < width) {
                if (!filled(colours[row + x])) {
                    x++;
                    continue;
                }
                int from = x;
                do {
                    x++;
                } while (x < width && x % tile != 0 && filled(colours[row + x]));
                int under = open[from];
                if (under >= 0 && corners[under * RECT_NUMBERS + 2] == x) {
                    corners[under * RECT_NUMBERS + 3] = (short) (y + 1);
                    next[from] = under;
                } else {
                    next[from] = add(from, y, x, y + 1);
                }
            }
            System.arraycopy(next, 0, open, 0, width);
        }
    }

    /** Whatever covers anything, and be it little: the veil's cells are seen through. */
    private static boolean filled(int abgr) {
        return abgr >>> 24 != 0;
    }

    private int add(int x0, int y0, int x1, int y1) {
        if ((rects + 1) * RECT_NUMBERS > corners.length) {
            corners = Arrays.copyOf(corners, 2 * corners.length);
        }
        int o = rects * RECT_NUMBERS;
        corners[o] = (short) x0;
        corners[o + 1] = (short) y0;
        corners[o + 2] = (short) x1;
        corners[o + 3] = (short) y1;
        return rects++;
    }
}
