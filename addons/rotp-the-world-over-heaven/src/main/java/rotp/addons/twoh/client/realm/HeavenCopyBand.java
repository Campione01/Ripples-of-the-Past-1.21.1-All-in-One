package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The faces the classic copy's band lights (REALM-FX.md 11.4): the placed blocks' faces in the two layers under the build
 * front that are open (the neighbour is air or does not hide the face), the tops and the sides at the steps. Adjacent
 * faces of one kind are merged into a run (tops and north / south sides along x, west / east sides along z, within a
 * slice of rows), so a copy of any size draws a few quads a row rather than five a block: a realm of radius 256
 * (ADDENDUM-60) has 206k columns. Slices of rows can be found again one at a time while a big copy fills a layer. Pure
 * over a cell query, so the contract holds it to the face-by-face rule on any world.
 */
public final class HeavenCopyBand {
    public static final int AIR = 0;
    /** A block that is not air but does not hide its neighbour's face (glass, leaves, plants). */
    public static final int SEE_THROUGH = 1;
    public static final int OCCLUDES = 2;
    /** Rows of the copy a slice holds. */
    public static final int SLICE_ROWS = 16;

    /** What stands at a world block. */
    @FunctionalInterface
    public interface Cells {
        int at(int x, int y, int z);
    }

    /** The copy's columns relative to its centre block, z-major with x rising; where each (x, z) is; where each row starts. */
    public static final class Columns {
        final int radius;
        final int side;
        final int[] xs;
        final int[] zs;
        final int[] index;
        final int[] rowStart;

        public Columns(int radius, int[] xs, int[] zs) {
            this.radius = radius;
            this.xs = xs;
            this.zs = zs;
            side = 2 * radius + 1;
            index = new int[side * side];
            Arrays.fill(index, -1);
            rowStart = new int[side + 1];
            int row = 0;
            for (int i = 0; i < xs.length; i++) {
                index[(zs[i] + radius) * side + xs[i] + radius] = i;
                while (row <= zs[i] + radius) rowStart[row++] = i;
            }
            while (row <= side) rowStart[row++] = xs.length;
        }

        public int size() {
            return xs.length;
        }

        public int x(int i) {
            return xs[i];
        }

        public int z(int i) {
            return zs[i];
        }

        public int radius() {
            return radius;
        }

        /** How many slices of SLICE_ROWS rows the copy has. */
        public int slices() {
            return (side + SLICE_ROWS - 1) / SLICE_ROWS;
        }

        /** The columns in slice s. */
        public int columnsIn(int s) {
            return rowStart[Math.min(side, (s + 1) * SLICE_ROWS)] - rowStart[Math.min(side, s * SLICE_ROWS)];
        }

        int at(int x, int z) {
            if (x < -radius || x > radius || z < -radius || z > radius) return -1;
            return index[(z + radius) * side + x + radius];
        }
    }

    private HeavenCopyBand() {}

    /** Every slice's runs, in one list (the whole copy at once). */
    public static List<float[]> runs(Cells cells, Columns cols, int ax, int ay, int az, int layer) {
        return rows(cells, cols, ax, ay, az, layer, -cols.radius, cols.radius);
    }

    /** Slice s's runs (rows -R + 16 s up to 15 more). */
    public static List<float[]> slice(Cells cells, Columns cols, int ax, int ay, int az, int layer, int s) {
        int z0 = -cols.radius + s * SLICE_ROWS;
        return rows(cells, cols, ax, ay, az, layer, z0, Math.min(cols.radius, z0 + SLICE_ROWS - 1));
    }

    /**
     * The runs of rows zLo..zHi at the front's whole layer {@code layer} (its top is y = ay + layer + 1), relative to the
     * copy's centre block (ax, ay, az): {x0, y0, z0, x1, y1, z1, below0, below1, axis}. A top (axis 1) covers x0..x1,
     * z0..z1 at y0 = y1; a side covers its wall from y0 to y1, axis 2 a north or south one (z0 = z1, along x), axis 0 a
     * west or east one (x0 = x1, along z). below0 / below1 are how far under the front its top and bottom edges are.
     */
    static List<float[]> rows(Cells cells, Columns cols, int ax, int ay, int az, int layer, int zLo, int zHi) {
        List<float[]> out = new ArrayList<>();
        int r = cols.radius;
        zLo = Math.max(zLo, -r);
        zHi = Math.min(zHi, r);
        if (zLo > zHi) return out;
        int start = cols.rowStart[zLo + r];
        int end = cols.rowStart[zHi + r + 1];
        int m = end - start;
        int[] xs = cols.xs;
        int[] zs = cols.zs;
        float frontY = layer + 1.0F;
        int[] above = new int[m];
        int[] here = new int[m];
        for (int dy = 0; dy >= -1; dy--) {
            int y = layer + dy;
            int wy = ay + y;
            for (int k = 0; k < m; k++) {
                here[k] = cells.at(ax + xs[start + k], wy, az + zs[start + k]);
            }
            if (dy == 0) {
                for (int k = 0; k < m; k++) {
                    above[k] = here[k] == AIR ? AIR : cells.at(ax + xs[start + k], wy + 1, az + zs[start + k]);
                }
            }
            float topBelow = frontY - (y + 1);
            float sideBottom = frontY - y;
            // along x: the tops, the north (-z) and the south (+z) sides
            int topStart = -1;
            int northStart = -1;
            int southStart = -1;
            for (int k = 0; k <= m; k++) {
                int i = start + k;
                boolean joined = k > 0 && k < m && zs[i] == zs[i - 1] && xs[i] == xs[i - 1] + 1;
                boolean solid = k < m && here[k] != AIR;
                boolean top = solid && above[k] != OCCLUDES;
                boolean north = solid && near(cells, cols, here, start, end, ax, wy, az, xs[i], zs[i] - 1) != OCCLUDES;
                boolean south = solid && near(cells, cols, here, start, end, ax, wy, az, xs[i], zs[i] + 1) != OCCLUDES;
                if (topStart >= 0 && (!joined || !top)) {
                    out.add(new float[] {xs[topStart], y + 1, zs[topStart], xs[i - 1] + 1, y + 1, zs[topStart] + 1, topBelow,
                            topBelow, 1});
                    topStart = -1;
                }
                if (northStart >= 0 && (!joined || !north)) {
                    out.add(new float[] {xs[northStart], y, zs[northStart], xs[i - 1] + 1, y + 1, zs[northStart], topBelow,
                            sideBottom, 2});
                    northStart = -1;
                }
                if (southStart >= 0 && (!joined || !south)) {
                    out.add(new float[] {xs[southStart], y, zs[southStart] + 1, xs[i - 1] + 1, y + 1, zs[southStart] + 1,
                            topBelow, sideBottom, 2});
                    southStart = -1;
                }
                if (top && topStart < 0) topStart = i;
                if (north && northStart < 0) northStart = i;
                if (south && southStart < 0) southStart = i;
            }
            // along z within the rows: the west (-x) and the east (+x) sides
            for (int x = -r; x <= r; x++) {
                int westStart = Integer.MIN_VALUE;
                int eastStart = Integer.MIN_VALUE;
                for (int z = zLo; z <= zHi + 1; z++) {
                    int i = z <= zHi ? cols.at(x, z) : -1;
                    boolean solid = i >= 0 && here[i - start] != AIR;
                    boolean west = solid && near(cells, cols, here, start, end, ax, wy, az, x - 1, z) != OCCLUDES;
                    boolean east = solid && near(cells, cols, here, start, end, ax, wy, az, x + 1, z) != OCCLUDES;
                    if (westStart != Integer.MIN_VALUE && !west) {
                        out.add(new float[] {x, y, westStart, x, y + 1, z, topBelow, sideBottom, 0});
                        westStart = Integer.MIN_VALUE;
                    }
                    if (eastStart != Integer.MIN_VALUE && !east) {
                        out.add(new float[] {x + 1, y, eastStart, x + 1, y + 1, z, topBelow, sideBottom, 0});
                        eastStart = Integer.MIN_VALUE;
                    }
                    if (west && westStart == Integer.MIN_VALUE) westStart = z;
                    if (east && eastStart == Integer.MIN_VALUE) eastStart = z;
                }
            }
            if (dy == 0) {
                int[] t = above;
                above = here;
                here = t;
            }
        }
        return out;
    }

    /** The cell at column (x, z) of this row: from the row when that column is in the rows walked, else asked. */
    private static int near(Cells cells, Columns cols, int[] row, int start, int end, int ax, int wy, int az, int x, int z) {
        int j = cols.at(x, z);
        return j >= start && j < end ? row[j - start] : cells.at(ax + x, wy, az + z);
    }
}
