package rotp.addons.d4c.mummy;

import java.util.Arrays;

/**
 * The mummified look of a Love Train vessel by stage, on ARGB texels (no client classes: the GameTest server tests it).
 * Stage 1 drains the colour a little; 2 is half desaturated parchment with the first fissures; 3 is dried leather with
 * deep creases; 4 is the dried corpse, a step darker again, wider cracked and still leather (SBR 74-78). Each stage
 * keeps the fissures of the stages before it. Up to 128 texels wide a texture is taken as one texel per model unit:
 * crack cells are {@link #CELL} texels, so a wider sheet has proportionally more of them. Wider textures are taken as
 * HD packs, with cells scaled by width/128 ({@link #cellSize}); crack widths grow with {@link #texelScale}, at most
 * twice. Alpha is kept exactly. The pixels equal those of tools/scratch/mummy/mummy_ref.py bit for bit: same doubles
 * in the same order.
 */
public final class D4CMummyLook {
    public static final int MAX_STAGE = 4;
    /** Crack cell size in texels on textures up to 128 wide. */
    public static final int CELL = 9;

    private static final double[] DESATURATION = {0.0, 0.40, 0.70, 0.90, 1.00};
    private static final double[] TONE = {0.0, 0.30, 0.55, 0.80, 1.00};
    private static final double[] CREASE = {0.0, 0.4, 0.8, 1.2, 2.0};
    private static final double[] COVERAGE = {0.0, 0.0, 0.20, 0.45, 0.80};
    private static final double[] FISSURE = {1.0, 1.0, 0.80, 0.70, 0.50};
    // crack width in texels of a 64-wide texture
    private static final double[] WIDTH = {0.0, 0.0, 1.0, 1.0, 1.5};
    private static final double[] DIM = {1.0, 1.0, 1.0, 1.0, 0.80};
    // the idle motion slows with the stage and stops at the corpse (the server's stun stops the rest)
    private static final float[] CLOCK_RATE = {1.0F, 0.85F, 0.60F, 0.35F, 0.02F};
    // ticks between two flakes of shed skin; 0 for none (sealed at 4)
    private static final int[] FLAKE_TICKS = {0, 0, 20, 8, 0};
    private static final double[] DARK = {0.17, 0.11, 0.07};
    private static final double[] LIGHT = {0.82, 0.71, 0.53};
    private static final double LUMA_R = 0.2126;
    private static final double LUMA_G = 0.7152;
    private static final double LUMA_B = 0.0722;

    private D4CMummyLook() {}

    public static int clamp(int stage) {
        return Math.max(0, Math.min(MAX_STAGE, stage));
    }

    public static float clockRate(int stage) {
        return CLOCK_RATE[clamp(stage)];
    }

    public static int flakeInterval(int stage) {
        return FLAKE_TICKS[clamp(stage)];
    }

    /** The colour a vertex is multiplied by where the texture cannot be dried: white at 0, dried leather at 4. */
    public static int tint(int stage) {
        int s = clamp(stage);
        double dim = (1.0 - 0.15 * TONE[s]) * DIM[s];
        int argb = 0xFF000000;
        for (int k = 0; k < 3; k++) {
            argb |= channel((1.0 + (LIGHT[k] - 1.0) * TONE[s]) * dim) << (16 - 8 * k);
        }
        return argb;
    }

    /** The dried texels; a copy of the input at stage 0. */
    public static int[] dry(int[] argb, int width, int height, int stage) {
        if (width <= 0 || height <= 0 || argb.length != width * height) {
            throw new IllegalArgumentException("texels " + argb.length + " for " + width + "x" + height);
        }
        int s = clamp(stage);
        if (s == 0) {
            return Arrays.copyOf(argb, argb.length);
        }
        int n = argb.length;
        double[] red = new double[n];
        double[] green = new double[n];
        double[] blue = new double[n];
        double[] lum = new double[n];
        double[] opaque = new double[n];
        for (int i = 0; i < n; i++) {
            int p = argb[i];
            red[i] = (p >> 16 & 255) / 255.0;
            green[i] = (p >> 8 & 255) / 255.0;
            blue[i] = (p & 255) / 255.0;
            lum[i] = (red[i] * LUMA_R + green[i] * LUMA_G) + blue[i] * LUMA_B;
            opaque[i] = (p >>> 24) > 0 ? 1.0 : 0.0;
        }
        double desaturation = DESATURATION[s];
        double tone = TONE[s];
        double crease = CREASE[s];
        double coverage = COVERAGE[s];
        double fissure = FISSURE[s];
        double crackWidth = WIDTH[s] * texelScale(width);
        double dim = DIM[s];
        Fissures map = coverage > 0.0 ? fissures(width, height) : null;
        int[] out = new int[n];
        double[] c = new double[3];
        for (int i = 0; i < n; i++) {
            int x = i % width;
            int y = i / width;
            double l = lum[i];
            c[0] = red[i];
            c[1] = green[i];
            c[2] = blue[i];
            for (int k = 0; k < 3; k++) {
                double v = c[k] + (l - c[k]) * desaturation;
                double ramp = DARK[k] + (LIGHT[k] - DARK[k]) * l;
                c[k] = v + (ramp - v) * tone;
            }
            if (crease > 0.0) {
                double acc = 0.0;
                double weight = 0.0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (nx >= 0 && nx < width && ny >= 0 && ny < height) {
                            int j = ny * width + nx;
                            acc += lum[j] * opaque[j];
                            weight += opaque[j];
                        }
                    }
                }
                double blur = weight > 0.0 ? acc / Math.max(weight, 1e-6) : l;
                double dip = Math.min(Math.max(blur - l, 0.0), 1.0);
                double f = 1.0 - Math.min(Math.max(dip * crease * 2.0, 0.0), 0.6);
                for (int k = 0; k < 3; k++) {
                    c[k] = c[k] * f;
                }
            }
            for (int k = 0; k < 3; k++) {
                c[k] = c[k] * dim;
            }
            if (map != null && map.border[i] < crackWidth && map.pair[i] < coverage) {
                for (int k = 0; k < 3; k++) {
                    c[k] = c[k] * fissure;
                }
            }
            out[i] = (argb[i] & 0xFF000000) | channel(c[0]) << 16 | channel(c[1]) << 8 | channel(c[2]);
        }
        return out;
    }

    /** The texels a stage cracks: cell borders as wide as the stage's crack whose pair hash is under its coverage. */
    public static boolean[] fissureTexels(int width, int height, int stage) {
        boolean[] on = new boolean[width * height];
        int s = clamp(stage);
        double coverage = COVERAGE[s];
        if (coverage > 0.0) {
            Fissures map = fissures(width, height);
            double crackWidth = WIDTH[s] * texelScale(width);
            for (int i = 0; i < on.length; i++) {
                on[i] = map.border[i] < crackWidth && map.pair[i] < coverage;
            }
        }
        return on;
    }

    /** Crack width multiplier: the texture's width over 64, at least 1, at most 2 (wider textures are HD packs). */
    public static int texelScale(int width) {
        return Math.min(2, Math.max(1, (width + 32) / 64));
    }

    /** Crack cell size in texels: {@link #CELL} up to 128 wide, CELL x width/128 for an HD pack. */
    public static int cellSize(int width) {
        return width <= 128 ? CELL : CELL * width / 128;
    }

    // border: second nearest cell point's distance minus the nearest one's (0 on a border)
    private record Fissures(double[] border, double[] pair) {}

    // Voronoi borders in texture space, so the cracks lie the same on every model wearing the texture
    private static Fissures fissures(int width, int height) {
        int cell = cellSize(width);
        int columns = width / cell + 3;
        int rows = height / cell + 3;
        int[] px = new int[columns * rows];
        int[] py = new int[columns * rows];
        for (int gy = -1; gy <= height / cell + 1; gy++) {
            for (int gx = -1; gx <= width / cell + 1; gx++) {
                int k = (gy + 1) * columns + gx + 1;
                px[k] = gx * cell + (int) (hash(gx, gy, 1) % cell);
                py[k] = gy * cell + (int) (hash(gx, gy, 2) % cell);
            }
        }
        double[] border = new double[width * height];
        double[] pair = new double[width * height];
        long[] best = new long[9];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int gx = x / cell;
                int gy = y / cell;
                int count = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int cx = gx + dx;
                        int cy = gy + dy;
                        int k = (cy + 1) * columns + cx + 1;
                        long d = (long) (px[k] - x) * (px[k] - x) + (long) (py[k] - y) * (py[k] - y);
                        // distance, then the cell's (gx, gy) as the reference's tuple sort breaks ties
                        best[count++] = d << 24 | (long) (cx + 1) << 12 | (cy + 1);
                    }
                }
                Arrays.sort(best);
                double d1 = Math.sqrt(best[0] >>> 24);
                double d2 = Math.sqrt(best[1] >>> 24);
                int i = y * width + x;
                border[i] = d2 - d1;
                int ax = (int) (best[0] >> 12 & 0xFFF) - 1;
                int ay = (int) (best[0] & 0xFFF) - 1;
                int bx = (int) (best[1] >> 12 & 0xFFF) - 1;
                int by = (int) (best[1] & 0xFFF) - 1;
                if (bx < ax || bx == ax && by < ay) {
                    int t = ax;
                    ax = bx;
                    bx = t;
                    t = ay;
                    ay = by;
                    by = t;
                }
                pair[i] = hash(ax * 31 + bx, ay * 31 + by, 3) / 4294967296.0;
            }
        }
        return new Fissures(border, pair);
    }

    static long hash(long x, long y, long seed) {
        long h = (x * 374761393L + y * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >>> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return (h ^ (h >>> 16)) & 0xFFFFFFFFL;
    }

    private static int channel(double v) {
        double clamped = v < 0.0 ? 0.0 : v > 1.0 ? 1.0 : v;
        return (int) (clamped * 255.0 + 0.5);
    }
}
