package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Over Heaven theme's sacred inside (R775, the owner's pick of 2026-12-13, "v4"): warm ivory vellum warming to pale
 * gold, the seams of gold leaf faint in its grain; over it, in order, a reduced light from above, a small tooled halo at
 * the top centre and small gilt filigree in the corners. Every pixel is one tone of a short ramp, chosen from the
 * grain, the light and the motif; the only blending is a 4 x 4 ordered dither on the seam of a step. The light and the
 * halo depend on where a pixel is, so the inside is painted for its own size, one texel per GUI pixel; the theme's
 * repeated tile is the grain alone, wrapped. Rows of 0xAARRGGBB. Pure.
 */
public final class SacredPage {
    /** The ramp, dark to light: warm ivory to pale gold. */
    static final int[] RAMP = {0xD5C08A, 0xDDCB9C, 0xE4D5AE, 0xEADDBD, 0xEFE5CB, 0xF4ECD8, 0xF8F3E4, 0xFBF8EF};
    /** The filigree turned from the light, straight, and turned to it (lit from the top left). */
    static final int GILT_SHADOW = 0xDABE70;
    static final int GILT = 0xE4CB7E;
    static final int GILT_LIGHT = 0xF2E4B2;
    /** The tile's side: two leaves, so the seams and the grain's lattice wrap with it. */
    public static final int TILE = 68;
    private static final int LEAF = 34;
    private static final int[][] BAYER = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
    private static final double SQRT_HALF = Math.sqrt(0.5);

    private SacredPage() {}

    // ---------------------------------------------------------------------------------------------- the inside
    /** The inside of {@code w} x {@code h} GUI pixels. */
    public static int[] inside(int w, int h) {
        double cx = (w - 1) / 2.0;
        double sy = -0.9 * h;
        double[][] shafts = new double[7][];
        for (int k = -3; k <= 3; k++) {
            double a = k * 0.12 + (noise(k, 0, 111) - 0.5) * 0.04;
            double half = 0.006 + 0.008 * noise(k, 1, 112);
            double reach = (0.35 + 0.3 * noise(k, 2, 113)) * h;
            shafts[k + 3] = new double[] {a, half, reach};
        }
        double r = Math.max(20.0, Math.min(0.3 * h, 0.2 * w));
        double hy = -0.2 * r;
        int gap = r > 50 ? 4 : 3;
        int rays = r > 50 ? 60 : 36;
        boolean[] punched = new boolean[w * h];
        boolean[] lit = new boolean[w * h];
        List<int[]> dots = circle(cx, hy, r, 4);
        for (int[] p : dots) {
            set(punched, w, h, p[0], p[1]);
        }
        for (int[] p : dots) {
            if (in(w, h, p[0] + 1, p[1] + 1) && !punched[(p[1] + 1) * w + p[0] + 1]) {
                lit[(p[1] + 1) * w + p[0] + 1] = true;
            }
        }
        Map<Long, double[]> one = h > 120 ? cornerReduced(24) : cornerSmall(16);
        int[] gilt = new int[w * h];
        for (Map.Entry<Long, double[]> e : one.entrySet()) {
            int x = (int) (e.getKey() >> 32);
            int y = (int) (long) e.getKey();
            double nx = e.getValue()[0];
            double ny = e.getValue()[1];
            gild(gilt, w, h, x, y, nx, ny);
            gild(gilt, w, h, w - 1 - x, y, -nx, ny);
            gild(gilt, w, h, x, h - 1 - y, nx, -ny);
            gild(gilt, w, h, w - 1 - x, h - 1 - y, -nx, -ny);
        }
        boolean[] shade = new boolean[w * h];
        for (Map.Entry<Long, double[]> e : one.entrySet()) {
            int x = (int) (e.getKey() >> 32);
            int y = (int) (long) e.getKey();
            for (int[] q : new int[][] {{x, y}, {w - 1 - x, y}, {x, h - 1 - y}, {w - 1 - x, h - 1 - y}}) {
                if (in(w, h, q[0] + 1, q[1] + 1) && gilt[(q[1] + 1) * w + q[0] + 1] == 0) {
                    shade[(q[1] + 1) * w + q[0] + 1] = true;
                }
            }
        }

        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (gilt[i] != 0) {
                    out[i] = 0xFF000000 | gilt[i];
                    continue;
                }
                // 1. the page: vellum grain, and the leaf's seams faint in it
                int lv = 3 + vellum(x, y, 121, 0.13, 0.07);
                int row = y / LEAF;
                int off = (int) (noise(row, 0, 122) * LEAF);
                if (y % LEAF == 0 && noise(x / 2, row, 123) > 0.5
                        || (x + off) % LEAF == 0 && noise(y / 2, (x + off) / LEAF, 124) > 0.5) {
                    lv--;
                }
                // 2. the light from above, in few steps, and a few faint shafts
                lv += glow(x, y, cx, w, h, 0.8, 0.9, 0.08, 2.4);
                double ang = StrictMath.atan2(x - cx, y - sy);
                for (double[] shaft : shafts) {
                    if (Math.abs(ang - shaft[0]) < shaft[1] && y < shaft[2]) {
                        if (1 - y / shaft[2] > bayer(x, y) * 0.6 + 0.1 && (x + y) % 2 == 0) {
                            lv++;
                        }
                        break;
                    }
                }
                // 3. the halo, small and light: a fine incised ring inside a row of punched dots, rays between
                double d = StrictMath.hypot(x - cx, y - hy);
                double inner = r - gap;
                if (Math.abs(d - inner) < 0.5) {
                    lv = 2;
                }
                else if (inner + 1 <= d && d <= r - 1) {
                    if (Math.abs(fraction(StrictMath.atan2(x - cx, y - hy) / (2 * Math.PI) * rays) - 0.5) > 0.42) {
                        lv--;
                    }
                }
                if (punched[i]) {
                    out[i] = 0xFF000000 | RAMP[1];
                    continue;
                }
                if (lit[i]) {
                    out[i] = 0xFF000000 | RAMP[7];
                    continue;
                }
                // 4. the filigree's shadow on the page
                if (shade[i]) {
                    lv--;
                }
                out[i] = 0xFF000000 | RAMP[Math.max(0, Math.min(7, lv))];
            }
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------- the tile
    /** The theme's tile: the page's grain alone, TILE x TILE, every lattice in it wrapping with the tile. */
    public static int[] tile() {
        int[] out = new int[TILE * TILE];
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                out[y * TILE + x] = 0xFF000000 | RAMP[Math.max(0, Math.min(7, 3 + tileGrain(x, y)))];
            }
        }
        return out;
    }

    /**
     * The page's grain as steps from the middle tone, as a function of the pixel modulo TILE: a fibre runs on past the
     * edge as a short one, the swell's lattice and the leaf's seams wrap.
     */
    public static int tileGrain(int x, int y) {
        int tx = Math.floorMod(x, TILE);
        int ty = Math.floorMod(y, TILE);
        int run = 3 + (int) (noise(ty, 0, 121) * 4);
        int fibre = Math.floorMod(tx + (int) (noise(ty, 1, 122) * 7), TILE) / run;
        double f = noise(fibre, ty, 123);
        int out = 0;
        if (f < 0.13 + 0.14 * (0.5 - swell(tx, ty))) {
            out--;
        }
        else if (f > 1 - 0.07) {
            out++;
        }
        if (noise(tx, ty, 125) < 0.005) {
            out--;
        }
        int row = ty / LEAF;
        int off = (int) (noise(row, 0, 126) * LEAF);
        if (ty % LEAF == 0 && noise(tx / 2, row, 127) > 0.5
                || (tx + off) % LEAF == 0 && noise(ty / 2, (tx + off) / LEAF % (TILE / LEAF), 128) > 0.5) {
            out--;
        }
        return out;
    }

    /** The tile's slow swell in how dense its dark fibres are, 0 to 1, on a lattice of one leaf that wraps with it. */
    public static double swell(int x, int y) {
        return wrappedNoise(Math.floorMod(x, TILE), Math.floorMod(y, TILE), LEAF, 124);
    }

    /** Value noise on a lattice of {@code cell} pixels that wraps every TILE, bilinear between its points. */
    private static double wrappedNoise(int x, int y, int cell, int seed) {
        int cells = TILE / cell;
        int x0 = x / cell;
        int y0 = y / cell;
        double fx = (double) (x % cell) / cell;
        double fy = (double) (y % cell) / cell;
        int x1 = (x0 + 1) % cells;
        int y1 = (y0 + 1) % cells;
        double top = noise(x0, y0, seed) + (noise(x1, y0, seed) - noise(x0, y0, seed)) * fx;
        double bottom = noise(x0, y1, seed) + (noise(x1, y1, seed) - noise(x0, y1, seed)) * fx;
        return top + (bottom - top) * fy;
    }

    // ---------------------------------------------------------------------------------------------- the painter's parts
    /** A hash of the pixel and the seed, 0 to 1 (the Hamon kit's grain hash). */
    static double noise(int x, int y, int seed) {
        long n = ((long) x * 374761393L + (long) y * 668265263L + (long) seed * 982451653L) & 0xFFFFFFFFL;
        n = ((n ^ (n >>> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((n ^ (n >>> 16)) & 0xFFFF) / 65535.0;
    }

    private static double bayer(int x, int y) {
        return (BAYER[y & 3][x & 3] + 0.5) / 16;
    }

    private static double valueNoise(int x, int y, int cell, int seed) {
        double gx = (double) x / cell;
        double gy = (double) y / cell;
        int x0 = (int) Math.floor(gx);
        int y0 = (int) Math.floor(gy);
        double fx = gx - x0;
        double fy = gy - y0;
        double a = noise(x0, y0, seed);
        double b = noise(x0 + 1, y0, seed);
        double c = noise(x0, y0 + 1, seed);
        double d = noise(x0 + 1, y0 + 1, seed);
        double top = a + (b - a) * fx;
        return top + (c + (d - c) * fx - top) * fy;
    }

    /** {@code t} in whole steps; only a narrow seam either side of a step is dithered. */
    private static int stepped(double t, int x, int y) {
        return (int) Math.floor(t + (bayer(x, y) - 0.5) * 0.3);
    }

    /**
     * The skin's grain as a step offset: short fibres along the rows, more of the darker ones where the skin is thicker
     * (a slow swell, so it shades by how dense the grain is, never by a patch), and a rare follicle.
     */
    private static int vellum(int x, int y, int seed, double dark, double light) {
        int run = 3 + (int) (noise(y, 0, seed) * 4);
        double f = noise((x + (int) (noise(y, 1, seed + 1) * 7)) / run, y, seed + 2);
        double swell = valueNoise(x, y, 37, seed + 3);
        int out = 0;
        if (f < dark + 0.14 * (0.5 - swell)) {
            out--;
        }
        else if (f > 1 - light) {
            out++;
        }
        if (noise(x, y, seed + 4) < 0.005) {
            out--;
        }
        return out;
    }

    /** Steps of light from above the top centre, in arcs. */
    private static int glow(int x, int y, double cx, int w, int h, double wide, double deep, double lift, double steps) {
        double d = StrictMath.hypot((x - cx) / (wide * w), (y + lift * h) / (deep * h));
        return Math.max(0, stepped(steps * (1 - d), x, y));
    }

    /** {@code v} modulo 1, never negative (as the painter's floor modulo). */
    private static double fraction(double v) {
        double m = v % 1.0;
        return m < 0 ? m + 1.0 : m;
    }

    /** Pixels every {@code every} pixels of arc along a circle (the halo's punched dots). */
    private static List<int[]> circle(double cx, double cy, double r, int every) {
        List<int[]> out = new ArrayList<>();
        int n = Math.max(8, (int) (2 * Math.PI * r / every));
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * i / n;
            out.add(new int[] {round(cx + r * StrictMath.sin(t)), round(cy + r * StrictMath.cos(t))});
        }
        return out;
    }

    /** Half to even, as the painter rounds. */
    private static int round(double v) {
        return (int) Math.rint(v);
    }

    private static long key(int x, int y) {
        return (long) x << 32 | y & 0xFFFFFFFFL;
    }

    /** A straight stroke: lit evenly (no normal); a pixel already drawn keeps its own. */
    private static void line(Map<Long, double[]> points, int x0, int y0, int x1, int y1) {
        int n = Math.max(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)), 1);
        for (int i = 0; i <= n; i++) {
            points.putIfAbsent(key(round(x0 + (double) ((x1 - x0) * i) / n), round(y0 + (double) ((y1 - y0) * i) / n)),
                    new double[] {0.0, 0.0});
        }
    }

    /**
     * An arc from angle a0 to a1 (degrees, 0 = right, 90 = down) whose radius goes from r0 to r1; each pixel keeps the
     * curve's normal, out from the centre.
     */
    private static void spiral(Map<Long, double[]> points, double cx, double cy, double r0, double r1, int a0, int a1) {
        int steps = (int) (Math.abs(a1 - a0) * Math.max(r0, r1) / 12) + 8;
        for (int i = 0; i <= steps; i++) {
            double f = (double) i / steps;
            double a = (a0 + (a1 - a0) * f) * (Math.PI / 180.0);
            double rr = r0 + (r1 - r0) * f;
            double cos = StrictMath.cos(a);
            double sin = StrictMath.sin(a);
            points.putIfAbsent(key(round(cx + rr * cos), round(cy + rr * sin)), new double[] {cos, sin});
        }
    }

    private static Map<Long, double[]> transposed(Map<Long, double[]> points) {
        Map<Long, double[]> out = new LinkedHashMap<>();
        for (Map.Entry<Long, double[]> e : points.entrySet()) {
            int x = (int) (e.getKey() >> 32);
            int y = (int) (long) e.getKey();
            out.put(key(y, x), new double[] {e.getValue()[1], e.getValue()[0]});
        }
        return out;
    }

    /**
     * One corner's filigree, top left, the same either side of its diagonal: each fillet along the edge ends in a small
     * open curl, one bowed stem between them, a short bud on the diagonal and a lozenge in the corner. Pixel -> the
     * stroke's normal there.
     */
    private static Map<Long, double[]> cornerReduced(int size) {
        int i = 4;
        Map<Long, double[]> half = new LinkedHashMap<>();
        int end = i + size - 5;
        line(half, i + 5, i, end, i);
        spiral(half, end, i + 3, 3, 1.5, -90, 150);
        Map<Long, double[]> p = new LinkedHashMap<>(half);
        p.putAll(transposed(half));
        double c = i + 0.62 * size;
        double rr = 0.42 * size;
        spiral(p, c, c, rr, rr, 185, 265);
        int m = round(c - rr * SQRT_HALF);
        for (int k = 1; k < 4; k++) {
            p.put(key(m + k, m + k), new double[] {0.0, 0.0});
        }
        p.put(key(m + 2, m + 1), new double[] {SQRT_HALF, -SQRT_HALF});
        p.put(key(m + 1, m + 2), new double[] {-SQRT_HALF, SQRT_HALF});
        lozenge(p, i);
        return p;
    }

    /** The filigree for a short inside: a fillet and its curl each way, one bowed stem, a small lozenge. */
    private static Map<Long, double[]> cornerSmall(int size) {
        int i = 4;
        Map<Long, double[]> half = new LinkedHashMap<>();
        int end = i + size - 5;
        line(half, i + 4, i, end, i);
        spiral(half, end, i + 3, 3, 1, -90, 180);
        Map<Long, double[]> p = new LinkedHashMap<>(half);
        p.putAll(transposed(half));
        double c = i + 0.6 * size;
        spiral(p, c, c, 0.38 * size, 0.38 * size, 190, 260);
        for (int[] d : new int[][] {{0, 1}, {1, 0}, {2, 1}, {1, 2}}) {
            p.put(key(i + d[0], i + d[1]), new double[] {d[0] - 1.0, d[1] - 1.0});
        }
        return p;
    }

    private static void lozenge(Map<Long, double[]> p, int i) {
        for (int[] d : new int[][] {{2, 0}, {0, 2}, {4, 2}, {2, 4}, {1, 1}, {3, 1}, {1, 3}, {3, 3}}) {
            p.put(key(i - 1 + d[0], i - 1 + d[1]), new double[] {(d[0] - 2) / 2.0, (d[1] - 2) / 2.0});
        }
    }

    /** A filigree pixel in the gilt its face turns to the light with: bright, dark, or a straight stroke's gilt. */
    private static void gild(int[] gilt, int w, int h, int x, int y, double nx, double ny) {
        if (in(w, h, x, y)) {
            double facing = -(nx + ny) * SQRT_HALF;
            gilt[y * w + x] = facing > 0.45 ? GILT_LIGHT : facing < -0.45 ? GILT_SHADOW : GILT;
        }
    }

    private static boolean in(int w, int h, int x, int y) {
        return x >= 0 && y >= 0 && x < w && y < h;
    }

    private static void set(boolean[] mask, int w, int h, int x, int y) {
        if (in(w, h, x, y)) {
            mask[y * w + x] = true;
        }
    }
}
