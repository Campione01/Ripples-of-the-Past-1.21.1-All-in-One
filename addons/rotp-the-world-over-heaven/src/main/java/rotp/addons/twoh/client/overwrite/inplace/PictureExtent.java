package rotp.addons.twoh.client.overwrite.inplace;

import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

/**
 * How much of a picture a model fills for the eye, so that all of them can be shown about as large. Its faces are laid on a
 * coarse grid without what is clear in their textures: a bee's wings are a thin line round nothing, and the webs of a frog's
 * feet mostly holes. Points are as the game draws them, x to the right and y down, in any unit. No client classes.
 */
final class PictureExtent {
    /** Whether a texture shows anything at a point of it, given as at a vertex. */
    interface Skin {
        boolean shows(float u, float v);
    }

    /**
     * A flat piece of a model.
     *
     * @param skin    null when it has no texture, and is seen whole
     * @param corners x, y, u and v of its three or four corners, in their order round it
     */
    record Face(@Nullable Skin skin, float[] corners) {
        /** How many values a corner has. */
        static final int CORNER = 4;

        Face {
            if (corners.length == 3 * CORNER) {
                corners = Arrays.copyOf(corners, 4 * CORNER);
                System.arraycopy(corners, 2 * CORNER, corners, 3 * CORNER, CORNER);
            }
        }

        /** One value of the point that lies so far along the first side and so far down from it, both from 0 to 1. */
        private float at(float along, float down, int value) {
            return (1 - down) * ((1 - along) * corners[value] + along * corners[CORNER + value])
                    + down * ((1 - along) * corners[3 * CORNER + value] + along * corners[2 * CORNER + value]);
        }

        private float side(int from, int to) {
            return (float) Math.hypot(corners[to * CORNER] - corners[from * CORNER],
                    corners[to * CORNER + 1] - corners[from * CORNER + 1]);
        }

        private float area() {
            float twice = 0;
            for (int i = 0; i < 4; i++) {
                int from = i * CORNER;
                int to = (i + 1) % 4 * CORNER;
                twice += corners[from] * corners[to + 1] - corners[to] * corners[from + 1];
            }
            return Math.abs(twice) / 2;
        }
    }

    /** The scale to draw the picture at, and the point of it that comes into the middle of its place. */
    record Fit(float scale, float x, float y) {}

    private record Box(float left, float top, float right, float bottom) {
        float width() {
            return right - left;
        }

        float height() {
            return bottom - top;
        }

        float longer() {
            return Math.max(width(), height());
        }
    }

    /** Along the longer side of the grid. */
    private static final int CELLS = 64;
    /** The grid is laid again, closer, while less of it than this is filled, so many times at most. */
    private static final float FILLED = 0.5F;
    private static final int GRIDS = 4;
    /** Rows and columns at the edge with less in them than this share of the fullest are the tips of something thin. */
    private static final float TIP = 0.2F;
    /** A face thinner than this many cells is seen on edge: the game draws nothing of it. */
    private static final float ON_EDGE = 0.25F;

    /** All that is seen, and that without the tips of its thin parts. */
    private final Box whole;
    private final Box body;

    private PictureExtent(Box whole, Box body) {
        this.whole = whole;
        this.body = body;
    }

    /** Null when nothing of these faces is seen. */
    @Nullable
    static PictureExtent of(List<Face> faces) {
        Box grid = round(faces);
        PictureExtent seen = null;
        for (int i = 0; i < GRIDS && grid != null && grid.longer() > 0; i++) {
            float cell = grid.longer() / CELLS;
            int[] columns = new int[CELLS + 1];
            int[] rows = new int[CELLS + 1];
            lay(faces, grid, cell, columns, rows);
            Box whole = filled(grid, cell, columns, rows, 0);
            if (whole == null) {
                break;
            }
            seen = new PictureExtent(whole, filled(grid, cell, columns, rows, TIP));
            if (whole.longer() >= FILLED * grid.longer()) {
                break;
            }
            grid = whole;
        }
        return seen;
    }

    /** How many times as wide as high it is without its tips. */
    float stretch() {
        return body.width() / body.height();
    }

    /**
     * How to show it as large as the others: this long without its tips, but with them never out of its place.
     *
     * @param side the length of its longer side
     * @param room the side of the square it stands in
     */
    Fit fit(float side, float room) {
        float scale = Math.min(side / body.longer(), room / whole.longer());
        float half = room / scale / 2;
        return new Fit(scale, middle(body.left, body.right, whole.left, whole.right, half),
                middle(body.top, body.bottom, whole.top, whole.bottom, half));
    }

    /** The body's middle, unless a tip would reach out on one side then. */
    private static float middle(float bodyFrom, float bodyTo, float from, float to, float half) {
        return Math.max(to - half, Math.min(from + half, (bodyFrom + bodyTo) / 2));
    }

    @Nullable
    private static Box round(List<Face> faces) {
        Box box = null;
        for (Face face : faces) {
            for (int i = 0; i < face.corners.length; i += Face.CORNER) {
                float x = face.corners[i];
                float y = face.corners[i + 1];
                box = box == null ? new Box(x, y, x, y)
                        : new Box(Math.min(box.left, x), Math.min(box.top, y), Math.max(box.right, x), Math.max(box.bottom, y));
            }
        }
        return box;
    }

    /** Counts in every column and row of the grid the cells in which something is seen. */
    private static void lay(List<Face> faces, Box grid, float cell, int[] columns, int[] rows) {
        boolean[] counted = new boolean[columns.length * rows.length];
        for (Face face : faces) {
            float along = Math.max(face.side(0, 1), face.side(2, 3));
            float down = Math.max(face.side(1, 2), face.side(3, 0));
            if (face.area() < ON_EDGE * cell * Math.max(along, down)) {
                continue;
            }
            int alongSteps = steps(along / cell);
            int downSteps = steps(down / cell);
            for (int i = 0; i < alongSteps * downSteps; i++) {
                float s = (i % alongSteps + 0.5F) / alongSteps;
                float t = (i / alongSteps + 0.5F) / downSteps;
                int column = (int) Math.floor((face.at(s, t, 0) - grid.left) / cell);
                int row = (int) Math.floor((face.at(s, t, 1) - grid.top) / cell);
                if (column < 0 || column >= columns.length || row < 0 || row >= rows.length
                        || counted[row * columns.length + column]
                        || face.skin != null && !face.skin.shows(face.at(s, t, 2), face.at(s, t, 3))) {
                    continue;
                }
                counted[row * columns.length + column] = true;
                columns[column]++;
                rows[row]++;
            }
        }
    }

    /** Close enough to leave no cell out, but with an end for a face that reaches far out of the grid. */
    private static int steps(float cells) {
        return Math.clamp((int) Math.ceil(cells * 1.5F), 1, 4 * CELLS);
    }

    /** From the first column and row to the last with at least this share of the fullest one in them; null for an empty grid. */
    @Nullable
    private static Box filled(Box grid, float cell, int[] columns, int[] rows, float share) {
        int most = Arrays.stream(columns).max().orElse(0);
        if (most == 0) {
            return null;
        }
        int leastInColumn = Math.max(1, Math.round(share * most));
        int leastInRow = Math.max(1, Math.round(share * Arrays.stream(rows).max().orElse(0)));
        int left = 0;
        int right = columns.length;
        int top = 0;
        int bottom = rows.length;
        while (columns[left] < leastInColumn) {
            left++;
        }
        while (columns[right - 1] < leastInColumn) {
            right--;
        }
        while (rows[top] < leastInRow) {
            top++;
        }
        while (rows[bottom - 1] < leastInRow) {
            bottom--;
        }
        return new Box(grid.left + left * cell, grid.top + top * cell, grid.left + right * cell, grid.top + bottom * cell);
    }
}
