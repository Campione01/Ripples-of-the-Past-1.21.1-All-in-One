package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The cracks of a first mark (ADDENDUM-55 sections 2, 9; reference "mark"; redrawn for the owner 2026-12-17): pure. One
 * fracture spreads from the touch. Cluster 0 at the touched point: three or four jagged rays at random angles round
 * it, two texels thick near the impact, most with a fork of random angle and length, one ring crack between two
 * neighbouring rays (a chip of broken space), and a 2 x 2 gap where the touch landed. Clusters 1 to 3 run on from three
 * of the rays, taken in a random order, one every 2 ticks. Each cluster crawls out in 2 ticks; the whole fracture holds
 * 5 ticks, then closes from its tips inward over 10 (the owner: a normal fade, a little quick). A white spark marks the
 * touch for the first 2 ticks. Each event grows its own way (the owner: different every time).
 * <p>
 * Classic: texels of 1/16 block, a block's pixels, on a plane turned to the viewer. Light comes from the upper left as
 * on the game's textures: the gap is near black, its far wall catches the light one texel below and right, and where the
 * gap is two texels wide its near wall is in shadow above and left. So every stroke is at least two texels and shaded
 * like a block's pixels. Realistic: the same paths as lines that taper from the impact ({@link #lines}). The same seed
 * gives the same cracks on every client. Not client-only, so the game-test server can check it.
 */
public final class MarkCracks {
    /** The gap. */
    public static final int CORE = 0x0B0614;
    /** The gap's near wall in shadow, where the gap is two texels wide. */
    public static final int DEEP = 0x3A2766;
    /** The far wall's lit lip. */
    public static final int LIP = 0xE4DAFF;
    /** The lip once the crack has begun to close. */
    public static final int LIP_DIM = 0x9C88DC;
    public static final int SPARK = 0xFFFFFF;
    public static final int SPARK_EDGE = 0xC9BCFF;
    public static final int CLUSTERS = 4;
    /** A cluster every this many ticks. */
    public static final float EVERY = 2.0F;
    public static final float GROW = 2.0F;
    /** The fracture is whole when the last cluster has crawled out. */
    public static final float SPREAD = (CLUSTERS - 1) * EVERY + GROW;
    public static final float HOLD = 5.0F;
    public static final float FADE = 10.0F;
    public static final float TICKS = SPREAD + HOLD + FADE;
    /** The lip dims after this part of the fade. */
    public static final double DIM = 0.4;
    /** The cracks' plane lies this far in front of the touched point, toward the viewer: they crack the air. */
    public static final float FRONT = 0.3F;
    /** The realistic crack's width (blocks) at the impact and at the tips. */
    public static final double WIDTH_ROOT = 0.055;
    public static final double WIDTH_TIP = 0.008;
    /**
     * A realistic run between two corners breaks into a sub-segment per this many texels (at least 2, at most 6), its
     * inner bends moved off the straight run by up to KINK texels either way (at most KINK_SHARE of the run), so it
     * reads as a fracture and not a tube of light. The width varies by up to WIDTH_JITTER either way along the run.
     */
    public static final double KINK_EVERY = 0.9;
    public static final double KINK = 0.3;
    public static final double KINK_SHARE = 0.16;
    public static final int KINKS_MAX = 6;
    public static final double WIDTH_JITTER = 0.2;
    /** A ray from the impact runs this many texels and up to SPAN more; a later cluster's run likewise. */
    static final int RAY_MIN = 5;
    static final int RAY_SPAN = 5;
    static final int RUN_MIN = 3;
    static final int RUN_SPAN = 5;
    /** The share of the circle before each ray: GAP_MIN plus up to GAP_SPAN, normalised. */
    static final double GAP_MIN = 0.55;
    static final double GAP_SPAN = 0.9;
    /** A ring crack spans a gap of at most this (radians), else the narrowest. */
    static final double RING_GAP = 2.3;
    /** The largest turn of a step of a path: JAG_MIN plus up to JAG_SPAN, per path (radians). */
    static final double JAG_MIN = 0.3;
    static final double JAG_SPAN = 0.35;
    static final float FORK_CHANCE = 0.85F;
    /** A fork turns off its path by FORK_TURN_MIN plus up to FORK_TURN_SPAN (radians), either way. */
    static final double FORK_TURN_MIN = 0.35;
    static final double FORK_TURN_SPAN = 0.75;
    /** A later cluster heads off its ray's heading by up to half this either way (radians). */
    static final double RUN_TURN = 1.1;
    /** The first texels of a ray are two wide. */
    static final int THICK = 3;
    static final double PX = 1.0 / 16.0;

    /**
     * One texel of a crack: where it is (texels right and up of the touch), how far it lies along the fracture from the
     * impact (texels), whether the gap is two texels wide there, and whether a step of the path ends on it (the corners
     * the realistic crack runs straight between).
     */
    public record Texel(int i, int j, double along, boolean thick, boolean node) {}

    /**
     * One cluster: its start (ticks after the touch), where it starts (texels), the distance along the fracture there,
     * its strokes (texels in path order, each beginning on the texel it grows from) and how far it crawls.
     */
    public record Crack(float start, int i, int j, double from, List<List<Texel>> strokes, double length) {}

    /** A realistic stroke: from a to b (blocks right and up on the plane), its width there and its light (0 to 1). */
    public record Line(double ax, double ay, double bx, double by, double width, double light) {}

    private MarkCracks() {}

    public static long pack(int i, int j) {
        return (long) i << 32 | (j & 0xFFFFFFFFL);
    }

    public static int unpackI(long key) {
        return (int) (key >> 32);
    }

    public static int unpackJ(long key) {
        return (int) key;
    }

    /**
     * The fracture of one first-mark event. The seed is the event's own, made by the server and sent with it, so every
     * client draws the same fracture and no two events draw the same one.
     */
    public static List<Crack> clusters(long seed) {
        List<Crack> out = new ArrayList<>(CLUSTERS);
        CanonRandom r = RefSeeds.random(seed, 4, 0);
        int rays = r.f() < 0.5F ? 3 : 4;
        // the rays leave the impact at random angles: random shares of the circle, the narrowest at least a third of
        // the widest, so no two rays run together
        double[] gaps = new double[rays];
        double sum = 0.0;
        for (int k = 0; k < rays; k++) {
            gaps[k] = GAP_MIN + GAP_SPAN * r.f();
            sum += gaps[k];
        }
        double heading = r.f() * 2.0 * Math.PI;
        List<List<Texel>> strokes = new ArrayList<>();
        List<List<double[]>> rayNodes = new ArrayList<>();
        double[] headings = new double[rays];
        for (int k = 0; k < rays; k++) {
            gaps[k] *= 2.0 * Math.PI / sum;
            List<double[]> nodes = new ArrayList<>();
            strokes.add(walk(r, 0, 0, heading, RAY_MIN + r.f() * RAY_SPAN, JAG_MIN + r.f() * JAG_SPAN, 0.0, THICK,
                    nodes));
            rayNodes.add(nodes);
            headings[k] = heading;
            if (r.f() < FORK_CHANCE) {
                strokes.add(fork(r, nodes, heading, 0.3 + 0.45 * r.f(), 2.0 + 3.5 * r.f()));
            }
            heading += gaps[k];
        }
        // a chip of broken space: a ring crack across the gap after a random ray, or across the narrowest gap
        int k = (int) (r.f() * rays);
        if (gaps[k] > RING_GAP) {
            for (int q = 0; q < rays; q++) {
                k = gaps[q] < gaps[k] ? q : k;
            }
        }
        List<double[]> na = rayNodes.get(k);
        List<double[]> nb = rayNodes.get((k + 1) % rays);
        double[] pa = na.get(Math.min(na.size() - 1, 1 + (int) (r.f() * 2)));
        double[] pb = nb.get(Math.min(nb.size() - 1, 1 + (int) (r.f() * 2)));
        List<int[]> chord = bresenham((int) pa[0], (int) pa[1], (int) pb[0], (int) pb[1]);
        List<Texel> ring = new ArrayList<>(chord.size());
        for (int q = 0; q < chord.size(); q++) {
            ring.add(new Texel(chord.get(q)[0], chord.get(q)[1], pa[2] + q, false, q == 0 || q == chord.size() - 1));
        }
        strokes.add(ring);
        out.add(crack(0.0F, 0, 0, 0.0, strokes));
        // the later clusters run on from three different rays, taken in a random order, at the tip or one step before
        int[] hosts = new int[rays];
        for (int q = 0; q < rays; q++) {
            int s = (int) (r.f() * (q + 1));
            hosts[q] = hosts[s];
            hosts[s] = q;
        }
        for (int c = 1; c < CLUSTERS; c++) {
            CanonRandom e = RefSeeds.random(seed, 4, c);
            int host = hosts[(c - 1) % rays];
            List<double[]> hn = rayNodes.get(host);
            double[] from = hn.get(hn.size() >= 3 && e.f() < 0.35F ? hn.size() - 2 : hn.size() - 1);
            double dir = headings[host] + (e.f() - 0.5) * RUN_TURN;
            List<double[]> nodes = new ArrayList<>();
            List<List<Texel>> own = new ArrayList<>();
            own.add(walk(e, (int) from[0], (int) from[1], dir, RUN_MIN + e.f() * RUN_SPAN, JAG_MIN + e.f() * JAG_SPAN,
                    from[2], 0, nodes));
            if (e.f() < 0.6F) {
                own.add(fork(e, nodes, dir, 0.35 + 0.3 * e.f(), 2.0 + 2.5 * e.f()));
            }
            out.add(crack(c * EVERY, (int) from[0], (int) from[1], from[2], own));
        }
        return List.copyOf(out);
    }

    /** A branch off a path: at a random node about {@code at} of the way along, turned a random way and amount. */
    private static List<Texel> fork(CanonRandom r, List<double[]> nodes, double heading, double at, double length) {
        double[] n = nodes.get(Math.max(1, Math.min(nodes.size() - 1, (int) Math.round(nodes.size() * at))));
        double turn = (FORK_TURN_MIN + FORK_TURN_SPAN * r.f()) * (r.f() < 0.5F ? 1 : -1);
        return walk(r, (int) n[0], (int) n[1], heading + turn, length, 0.3, n[2], 0, new ArrayList<>());
    }

    private static Crack crack(float start, int i, int j, double from, List<List<Texel>> strokes) {
        double end = from;
        List<List<Texel>> copies = new ArrayList<>(strokes.size());
        for (List<Texel> stroke : strokes) {
            copies.add(List.copyOf(stroke));
            for (Texel x : stroke) {
                end = Math.max(end, x.along());
            }
        }
        return new Crack(start, i, j, from, List.copyOf(copies), Math.max(1.0, end - from));
    }

    /**
     * A jagged path from (i, j) on the texel grid, heading about {@code heading} for about {@code length} texels in steps
     * of 2 or 3, each step turned by up to {@code jag}; its texels from (i, j) on, and the step ends {i, j, along} into
     * nodes.
     */
    private static List<Texel> walk(CanonRandom r, int i, int j, double heading, double length, double jag, double along0,
                                    int thick, List<double[]> nodes) {
        List<Texel> out = new ArrayList<>();
        out.add(new Texel(i, j, along0, along0 < thick, true));
        nodes.add(new double[] {i, j, along0});
        double along = 0.0;
        while (along < length - 0.5) {
            int step = 2 + (int) (r.f() * 2);
            double a = heading + (r.f() - 0.5) * 2.0 * jag;
            // StrictMath: the same texels on every client's JVM
            int i1 = i + (int) Math.rint(StrictMath.cos(a) * step);
            int j1 = j + (int) Math.rint(StrictMath.sin(a) * step);
            List<int[]> line = bresenham(i, j, i1, j1);
            for (int k = 1; k < line.size(); k++) {
                along += 1.0;
                out.add(new Texel(line.get(k)[0], line.get(k)[1], along0 + along, along0 + along < thick,
                        k == line.size() - 1));
            }
            i = i1;
            j = j1;
            nodes.add(new double[] {i, j, along0 + along});
        }
        return out;
    }

    public static List<int[]> bresenham(int i0, int j0, int i1, int j1) {
        List<int[]> pts = new ArrayList<>();
        int di = Math.abs(i1 - i0);
        int dj = -Math.abs(j1 - j0);
        int si = i0 < i1 ? 1 : -1;
        int sj = j0 < j1 ? 1 : -1;
        int err = di + dj;
        int i = i0;
        int j = j0;
        while (true) {
            pts.add(new int[] {i, j});
            if (i == i1 && j == j1) {
                break;
            }
            int e2 = 2 * err;
            if (e2 >= dj) {
                err += dj;
                i += si;
            }
            if (e2 <= di) {
                err += di;
                j += sj;
            }
        }
        return pts;
    }

    /** 0 until the fracture has held, rising to 1 over the fade. */
    public static double closing(double t) {
        return Math.max(0.0, Math.min(1.0, (t - SPREAD - HOLD) / FADE));
    }

    /** How far (texels from its start) a cluster has crawled t ticks after the touch, or -1 before it starts. */
    public static double shown(Crack c, double t) {
        double age = t - c.start();
        return age < 0 ? -1.0 : c.length() * Math.min(1.0, age / GROW) + 0.5;
    }

    /** The fracture's longest distance from the impact (texels). */
    public static double reach(List<Crack> cracks) {
        double reach = 1.0;
        for (Crack c : cracks) {
            reach = Math.max(reach, c.from() + c.length());
        }
        return reach;
    }

    /** The closing at which a texel goes: the tips first, the impact last, a little ragged. */
    public static double until(Texel x, double reach) {
        return 0.08 + 0.92 * (1.0 - x.along() / reach) + (RefSeeds.bayer(x.i(), x.j()) - 0.5) * 0.1;
    }

    /** The texels (packed i, j -> colour) of the fracture t ticks after the touch. */
    public static Long2IntLinkedOpenHashMap texels(List<Crack> cracks, double t) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        if (t < 0 || t >= TICKS) {
            return out;
        }
        double u = closing(t);
        double reach = reach(cracks);
        LongLinkedOpenHashSet core = new LongLinkedOpenHashSet();
        LongLinkedOpenHashSet thick = new LongLinkedOpenHashSet();
        for (Crack c : cracks) {
            double shown = shown(c, t);
            if (shown < 0) {
                continue;
            }
            for (List<Texel> stroke : c.strokes()) {
                Texel prev = null;
                for (Texel x : stroke) {
                    if (x.along() - c.from() > shown) {
                        break;
                    }
                    if (u < until(x, reach)) {
                        long key = pack(x.i(), x.j());
                        core.add(key);
                        if (x.thick() && prev != null) {
                            // the second texel on the shadow side: above a level step, left of a steep one
                            long wide = Math.abs(x.i() - prev.i()) >= Math.abs(x.j() - prev.j()) ? pack(x.i(), x.j() + 1)
                                    : pack(x.i() - 1, x.j());
                            core.add(wide);
                            thick.add(wide);
                            thick.add(key);
                        }
                    }
                    prev = x;
                }
            }
        }
        if (u < 0.97) {
            for (long key : new long[] {pack(0, 0), pack(-1, 0), pack(0, 1), pack(-1, 1)}) {
                core.add(key);
                thick.add(key);
            }
        }
        int lip = u < DIM ? LIP : LIP_DIM;
        for (long key : core) {
            int i = unpackI(key);
            int j = unpackJ(key);
            for (long q : new long[] {pack(i + 1, j), pack(i, j - 1)}) {
                if (!core.contains(q)) {
                    out.putIfAbsent(q, lip);
                }
            }
        }
        for (long key : thick) {
            int i = unpackI(key);
            int j = unpackJ(key);
            for (long q : new long[] {pack(i - 1, j), pack(i, j + 1)}) {
                if (!core.contains(q) && !out.containsKey(q)) {
                    out.put(q, DEEP);
                }
            }
        }
        for (long key : core) {
            out.put(key, CORE);
        }
        return out;
    }

    /** The touch's spark for the first 2 ticks (added light). */
    public static Long2IntLinkedOpenHashMap spark(double t) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        if (t < 0 || t >= 2) {
            return out;
        }
        out.put(pack(0, 0), SPARK);
        out.put(pack(1, 0), SPARK);
        out.put(pack(0, 1), SPARK);
        out.put(pack(1, 1), SPARK);
        if (t < 1) {
            out.put(pack(-1, 0), SPARK_EDGE);
            out.put(pack(2, 1), SPARK_EDGE);
            out.put(pack(0, 2), SPARK_EDGE);
            out.put(pack(1, -1), SPARK_EDGE);
        }
        return out;
    }

    /**
     * The realistic cracks t ticks after the touch: the same paths as runs between their corners (the step ends, each
     * moved off its texel's centre by a fixed amount of its own, so no run follows the texel grid), each run broken by
     * small fixed kinks (see {@link #kinked}) with its width varying a little along it. A run grows smoothly while its
     * cluster crawls; the width tapers from {@link #WIDTH_ROOT} at the impact to {@link #WIDTH_TIP} at the farthest tip
     * and the light is strongest at the impact; while the fracture closes, the runs shorten from the tips inward, narrow
     * and dim, as the classic texels go.
     */
    public static List<Line> lines(List<Crack> cracks, double t) {
        List<Line> out = new ArrayList<>();
        if (t < 0 || t >= TICKS) {
            return out;
        }
        double u = closing(t);
        double reach = reach(cracks);
        // past this distance from the impact the crack has closed (the classic texels' until(), without the dither)
        double front = reach * (1.0 - Math.max(0.0, u - 0.08) / 0.92);
        for (Crack c : cracks) {
            double shown = shown(c, t);
            if (shown < 0) {
                continue;
            }
            double end = Math.min(c.from() + shown, front);
            for (List<Texel> stroke : c.strokes()) {
                Texel a = null;
                for (Texel x : stroke) {
                    if (!x.node()) {
                        continue;
                    }
                    if (a != null && a.along() < end) {
                        double k = Math.min(1.0, (end - a.along()) / Math.max(1.0e-6, x.along() - a.along()));
                        double[][] path = kinked(a, x);
                        for (int m = 0; m + 1 < path.length && path[m][2] < k; m++) {
                            double[] p = path[m];
                            double[] q = path[m + 1];
                            double cut = Math.min(1.0, (k - p[2]) / (q[2] - p[2]));
                            double f = Math.min(1.0, (a.along() + (p[2] + 0.5 * cut * (q[2] - p[2]))
                                    * (x.along() - a.along())) / reach);
                            double open = Math.max(0.0, Math.min(1.0, (0.08 + 0.92 * (1.0 - f) - u) / 0.12));
                            if (open > 0.0) {
                                double width = (WIDTH_TIP + (WIDTH_ROOT - WIDTH_TIP) * Math.pow(1.0 - f, 1.3))
                                        * (1.0 - 0.45 * u) * (0.4 + 0.6 * open) * 0.5 * (p[3] + q[3]);
                                out.add(new Line(p[0], p[1], p[0] + (q[0] - p[0]) * cut, p[1] + (q[1] - p[1]) * cut,
                                        Math.min(WIDTH_ROOT, width), open * (1.0 - 0.5 * u) * (0.55 + 0.45 * (1.0 - f))));
                            }
                        }
                    }
                    a = x;
                }
            }
        }
        return out;
    }

    /**
     * The run from corner a to corner b as fixed bends {x, y, s, w}: blocks right and up of the touch, the share of the
     * run (0 at a, 1 at b) and the width's factor there. The ends are the corners themselves (their factor shared with
     * the runs that meet there), so the runs still join; the bends between them sit at slightly uneven shares, moved
     * off the straight run sideways by up to {@link #KINK} texels.
     */
    static double[][] kinked(Texel a, Texel b) {
        double[] pa = corner(a);
        double[] pb = corner(b);
        double dx = pb[0] - pa[0];
        double dy = pb[1] - pa[1];
        double len = Math.hypot(dx, dy);
        int n = Math.max(2, Math.min(KINKS_MAX, (int) Math.round(len / PX / KINK_EVERY)));
        double reach = Math.min(KINK * PX, KINK_SHARE * len);
        double nx = len > 0.0 ? -dy / len : 0.0;
        double ny = len > 0.0 ? dx / len : 0.0;
        CanonRandom r = RefSeeds.random(a.i(), a.j(), b.i(), b.j(), 0x4B696E6BL);
        double[][] path = new double[n + 1][];
        path[0] = new double[] {pa[0], pa[1], 0.0, widthAt(a)};
        path[n] = new double[] {pb[0], pb[1], 1.0, widthAt(b)};
        double side = r.f() < 0.5F ? -1.0 : 1.0;
        for (int m = 1; m < n; m++) {
            double share = (m + 0.3 * (r.f() - 0.5)) / n;
            // mostly alternating sides, a bend of at least 0.35 of the reach, so every sub-segment turns visibly
            side = r.f() < 0.75F ? -side : side;
            double off = side * reach * (0.35 + 0.65 * r.f());
            double w = 1.0 + WIDTH_JITTER * (2.0 * r.f() - 1.0);
            path[m] = new double[] {pa[0] + dx * share + nx * off, pa[1] + dy * share + ny * off, share, w};
        }
        return path;
    }

    /** The width's factor at a corner: 1 at the impact, else within WIDTH_JITTER of 1, fixed by the texel. */
    static double widthAt(Texel x) {
        if (x.i() == 0 && x.j() == 0) {
            return 1.0;
        }
        long h = RefSeeds.mix(x.i(), x.j(), 0x57696474L);
        return 1.0 + WIDTH_JITTER * (((h >>> 32) & 0xFFFF) / 65535.0 * 2.0 - 1.0);
    }

    /** A corner of the realistic crack (blocks right and up of the touch): its texel's centre, moved up to 0.35 texel. */
    static double[] corner(Texel x) {
        if (x.i() == 0 && x.j() == 0) {
            return new double[] {0.5 * PX, 0.5 * PX};
        }
        long h = RefSeeds.mix(x.i(), x.j(), 0x4D61726BL);
        double dx = ((h & 0xFFFF) / 65535.0 - 0.5) * 0.7;
        double dy = (((h >>> 16) & 0xFFFF) / 65535.0 - 0.5) * 0.7;
        return new double[] {(x.i() + 0.5 + dx) * PX, (x.j() + 0.5 + dy) * PX};
    }

    /** The impact's strength t ticks after the touch: whole until the fracture closes, gone with its last texels. */
    public static double impact(double t) {
        if (t < 0 || t >= TICKS) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, (0.97 - closing(t)) / 0.12));
    }
}
