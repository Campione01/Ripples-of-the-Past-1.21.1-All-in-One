package rotp.addons.scarymonsters.client.tool;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/**
 * The dinosaur teeth of a dinosaurized item (design 6.5.1), computed from its own texture on its own texel grid. Pure:
 * ARGB arrays in and out, so the rule is checked headless against the reference ({@code tools/mockup/teeth.py}).
 */
public final class DinosaurTeeth {
    /** Vanilla's cutout threshold, 0.1. */
    public static final int ALPHA_MIN = 26;
    public static final int PERIOD = 2;
    public static final int MIN_THICK = 3;
    public static final int TIP_LENGTH = 2;
    /** Bone white with a dark root (coordinator 08:1x). */
    public static final int TOOTH = 0xFFEEE8D5;
    public static final int ROOT = 0xFF3E2622;
    /** HumanoidModel boxes (u, v, width, height, depth) in the 64x32 armour layout: head, body, arm, leg. */
    public static final int[][] ARMOUR_LAYER_1 = {{0, 0, 8, 8, 8}, {16, 16, 8, 12, 4}, {40, 16, 4, 12, 4}, {0, 16, 4, 12, 4}};
    public static final int[][] ARMOUR_LAYER_2 = {{16, 16, 8, 12, 4}, {0, 16, 4, 12, 4}};
    private static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    private DinosaurTeeth() {}

    /** The overlay of an item texture: transparent but for the teeth and their roots. */
    public static int[] overlay(int[] argb, int width, int height) {
        return overlay(argb, width, height, true);
    }

    /** {@code bite} false leaves out the inward bite at the canvas border (armour faces, whose borders are box edges). */
    public static int[] overlay(int[] argb, int width, int height, boolean bite) {
        return new Pass(argb, width, height).run(bite);
    }

    /**
     * Worn armour (design 6.5.4): teeth around the openings inside each face, and a hem along each box's lower edge,
     * one tooth on every other column below its lowest armour texel, or bitten into it where it reaches the bottom.
     * The boxes are in texels of this texture.
     */
    public static int[] armourOverlay(int[] argb, int width, int height, int[][] boxes) {
        int[] out = new int[width * height];
        for (int[] box : boxes) {
            int u = box[0], v = box[1], w = box[2], h = box[3], d = box[4];
            int[][] faces = {{u, v + d, d, h}, {u + d, v + d, w, h}, {u + d + w, v + d, d, h}, {u + 2 * d + w, v + d, w, h}};
            for (int[] face : faces) {
                int fx = face[0], fy = face[1], fw = face[2], fh = face[3];
                int[] piece = new int[fw * fh];
                for (int y = 0; y < fh; y++) {
                    for (int x = 0; x < fw; x++) {
                        int sx = fx + x, sy = fy + y;
                        piece[y * fw + x] = sx < width && sy < height ? argb[sy * width + sx] : 0;
                    }
                }
                int[] layer = overlay(piece, fw, fh, false);
                for (int y = 0; y < fh; y++) {
                    for (int x = 0; x < fw; x++) {
                        int sx = fx + x, sy = fy + y;
                        if (alpha(layer[y * fw + x]) > 0 && sx < width && sy < height) out[sy * width + sx] = layer[y * fw + x];
                    }
                }
            }
            int top = v + d, bottom = v + d + h - 1;
            for (int i = 0, x = u; x < u + 2 * d + 2 * w; i++, x++) {
                if (x >= width) break;
                int lowest = -1;
                for (int y = Math.min(bottom, height - 1); y >= top; y--) {
                    if (alpha(argb[y * width + x]) >= ALPHA_MIN) {
                        lowest = y;
                        break;
                    }
                }
                if (i % PERIOD != 0 || lowest < 0) continue;
                if (lowest < bottom) {
                    if (lowest + 1 < height) out[(lowest + 1) * width + x] = TOOTH;
                } else {
                    out[lowest * width + x] = TOOTH;
                    if (lowest > top && alpha(argb[(lowest - 1) * width + x]) >= ALPHA_MIN) out[(lowest - 1) * width + x] = ROOT;
                }
            }
        }
        return out;
    }

    static int alpha(int argb) {
        return argb >>> 24;
    }

    private static final class Pass {
        private final int width, height;
        private final boolean[] mask;
        private final int[] out;

        Pass(int[] argb, int width, int height) {
            this.width = width;
            this.height = height;
            this.mask = new boolean[width * height];
            for (int i = 0; i < mask.length; i++) mask[i] = alpha(argb[i]) >= ALPHA_MIN;
            this.out = new int[width * height];
        }

        int[] run(boolean bite) {
            Set<Integer> seen = new HashSet<>();
            for (List<int[]> loop : boundaryLoops()) {
                int count = 0;
                for (int[] texel : loop) {
                    int x = texel[0], y = texel[1];
                    if (!seen.add(y * width + x)) continue;
                    int nx = 0, ny = 0;
                    for (int[] dir : DIRS) {
                        if (!solid(x + dir[0], y + dir[1])) {
                            nx += dir[0];
                            ny += dir[1];
                        }
                    }
                    nx = Integer.signum(nx);
                    ny = Integer.signum(ny);
                    if (nx == 0 && ny == 0 || thickness(x, y, nx, ny) < MIN_THICK) continue;
                    count++;
                    if ((count - 1) % PERIOD != 0) continue;
                    int tx = x + nx, ty = y + ny;
                    if (nx != 0 && ny != 0) {
                        if (!taken(tx, ty)) {
                            // the root sits in the stair notch, so it touches the rim texel and the next step
                            if (!notch(x + nx, y, x, y, x, y, x + nx, y - ny, tx, ty)) {
                                notch(x, y + ny, x, y, x - nx, y + ny, x, y, tx, ty);
                            }
                            continue;
                        }
                    } else if (!taken(tx, ty)) {
                        if (!touchesOther(tx, ty, x, y, x, y, x, y)) set(tx, ty, TOOTH);
                        continue;
                    }
                    if (bite && !inside(tx, ty)) {
                        set(x, y, TOOTH);
                        if (solid(x - nx, y - ny)) set(x - nx, y - ny, ROOT);
                    }
                }
            }
            strandTips();
            return out;
        }

        private boolean notch(int cx, int cy, int ax, int ay, int bx, int by, int ex, int ey, int tx, int ty) {
            if (taken(cx, cy) || touchesOther(cx, cy, ax, ay, bx, by, ex, ey)) return false;
            set(cx, cy, ROOT);
            set(tx, ty, TOOTH);
            return true;
        }

        private void strandTips() {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (!mask[y * width + x]) continue;
                    int around = 0, mx = 0, my = 0;
                    for (int ox = -1; ox <= 1; ox++) {
                        for (int oy = -1; oy <= 1; oy++) {
                            if ((ox != 0 || oy != 0) && solid(x + ox, y + oy)) {
                                around++;
                                mx -= ox;
                                my -= oy;
                            }
                        }
                    }
                    if (around == 0 || around > 2) continue;
                    int sx = Integer.signum(mx), sy = Integer.signum(my);
                    if (sx == 0 && sy == 0) continue;
                    int px = x + sx, py = y + sy;
                    for (int step = 0; step < TIP_LENGTH; step++) {
                        if (taken(px, py)) break;
                        set(px, py, step == TIP_LENGTH - 1 ? TOOTH : ROOT);
                        px += sx;
                        py += sy;
                    }
                }
            }
        }

        /** The rim texels in boundary order: the edges between mask and empty, linked corner to corner into loops. */
        private List<List<int[]>> boundaryLoops() {
            // corners ordered top-left first; each corner's outgoing edges in the order they were found
            TreeMap<Integer, ArrayDeque<int[]>> edges = new TreeMap<>();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (!mask[y * width + x]) continue;
                    if (!solid(x, y - 1)) edge(edges, x, y, x + 1, y, x, y);
                    if (!solid(x + 1, y)) edge(edges, x + 1, y, x + 1, y + 1, x, y);
                    if (!solid(x, y + 1)) edge(edges, x + 1, y + 1, x, y + 1, x, y);
                    if (!solid(x - 1, y)) edge(edges, x, y + 1, x, y, x, y);
                }
            }
            List<List<int[]>> loops = new ArrayList<>();
            while (!edges.isEmpty()) {
                int corner = edges.firstKey();
                List<int[]> loop = new ArrayList<>();
                ArrayDeque<int[]> out;
                while ((out = edges.get(corner)) != null) {
                    int[] next = out.pollFirst();
                    if (out.isEmpty()) edges.remove(corner);
                    loop.add(new int[] {next[2], next[3]});
                    corner = cornerKey(next[0], next[1]);
                }
                loops.add(loop);
            }
            return loops;
        }

        private void edge(TreeMap<Integer, ArrayDeque<int[]>> edges, int fromX, int fromY, int toX, int toY, int x, int y) {
            edges.computeIfAbsent(cornerKey(fromX, fromY), key -> new ArrayDeque<>()).addLast(new int[] {toX, toY, x, y});
        }

        private int cornerKey(int x, int y) {
            return y * (width + 1) + x;
        }

        private int thickness(int x, int y, int nx, int ny) {
            int run = 0;
            while (run < MIN_THICK && solid(x, y)) {
                run++;
                x -= nx;
                y -= ny;
            }
            return run;
        }

        private boolean touchesOther(int x, int y, int ax, int ay, int bx, int by, int cx, int cy) {
            for (int[] dir : DIRS) {
                int ox = x + dir[0], oy = y + dir[1];
                if (solid(ox, oy) && !(ox == ax && oy == ay) && !(ox == bx && oy == by) && !(ox == cx && oy == cy)) return true;
            }
            return false;
        }

        private boolean inside(int x, int y) {
            return x >= 0 && x < width && y >= 0 && y < height;
        }

        private boolean solid(int x, int y) {
            return inside(x, y) && mask[y * width + x];
        }

        private boolean taken(int x, int y) {
            return !inside(x, y) || mask[y * width + x] || alpha(out[y * width + x]) > 0;
        }

        private void set(int x, int y, int colour) {
            out[y * width + x] = colour;
        }
    }
}
