package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.Arrays;

/** Which cells of a body's pictures lie on the body as it is seen, and how it is built, row by row. Worker thread only. */
final class PixelMask {
    private static final double FLAT = 1.0E-9;

    final int width = PixelPlaces.BODY_WIDE;
    final int height = PixelPlaces.BODY_HIGH;
    final int left = width / 2;
    final int below = PixelPlaces.BODY_BELOW;
    private final boolean[] in = new boolean[width * height];
    /** Of each row the first cell on the body and the one after the last, from the picture's left edge; alike where there is none. */
    private final int[] from = new int[height];
    private final int[] to = new int[height];
    /** The rows and the columns there is anything of it in, the ends not in them. */
    int low;
    int high;
    int first;
    int last;

    void take(PixelShape shape, double cell) {
        Arrays.fill(in, false);
        for (int f = 0; f < shape.size(); f++) {
            int o = f * PixelShape.FACE;
            triangle(shape.faces, o, o + 2, o + 4, cell);
            triangle(shape.faces, o, o + 4, o + 6, cell);
        }
        low = height;
        high = 0;
        first = width;
        last = 0;
        for (int y = 0; y < height; y++) {
            from[y] = 0;
            to[y] = 0;
            int row = y * width;
            for (int x = 0; x < width; x++) {
                if (in[row + x]) {
                    from[y] = to[y] == 0 ? x : from[y];
                    to[y] = x + 1;
                }
            }
            if (to[y] > 0) {
                low = Math.min(low, y);
                high = y + 1;
                first = Math.min(first, from[y]);
                last = Math.max(last, to[y]);
            }
        }
    }

    boolean empty() {
        return high <= low;
    }

    /** Cells as {@link PixelPicture} counts them, from the picture's middle. */
    boolean on(int i, int j) {
        int x = i + left;
        int y = j + below;
        return x >= 0 && x < width && y >= 0 && y < height && in[y * width + x];
    }

    /** The row at this share of its height, 0 its lowest, or the nearest one below it that has anything of the body. */
    int row(double share) {
        int y = Math.clamp((int) (low + share * (high - low)), low, high - 1);
        while (to[y] == from[y]) {
            y--;
        }
        return y - below;
    }

    /** The left edge of the body in a row {@link #row} gave, in cells from the middle; {@link #end} the right one. */
    int start(int j) {
        return from[j + below] - left;
    }

    int end(int j) {
        return to[j + below] - left;
    }

    /** How many cells of a row hang together from its left edge on, or from its right one: a leg, if there is a gap beside it. */
    int outer(int j, boolean fromLeft) {
        int row = (j + below) * width;
        int x = fromLeft ? from[j + below] : to[j + below] - 1;
        int count = 0;
        while (x >= 0 && x < width && in[row + x]) {
            count++;
            x += fromLeft ? 1 : -1;
        }
        return count;
    }

    private void triangle(float[] at, int a, int b, int c, double cell) {
        double ax = at[a] / cell + left;
        double ay = at[a + 1] / cell + below;
        double bx = at[b] / cell + left;
        double by = at[b + 1] / cell + below;
        double cx = at[c] / cell + left;
        double cy = at[c + 1] / cell + below;
        double area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        if (Math.abs(area) < FLAT) {
            return;
        }
        double way = Math.signum(area);
        int y0 = Math.max((int) Math.floor(Math.min(ay, Math.min(by, cy))), 0);
        int y1 = Math.min((int) Math.ceil(Math.max(ay, Math.max(by, cy))), height);
        int x0 = Math.max((int) Math.floor(Math.min(ax, Math.min(bx, cx))), 0);
        int x1 = Math.min((int) Math.ceil(Math.max(ax, Math.max(bx, cx))), width);
        for (int y = y0; y < y1; y++) {
            double py = y + 0.5;
            for (int x = x0; x < x1; x++) {
                double px = x + 0.5;
                if (way * ((bx - ax) * (py - ay) - (by - ay) * (px - ax)) >= 0.0 && way * ((cx - bx) * (py - by) - (cy - by) * (px - bx)) >= 0.0
                        && way * ((ax - cx) * (py - cy) - (ay - cy) * (px - cx)) >= 0.0) {
                    in[y * width + x] = true;
                }
            }
        }
    }
}
