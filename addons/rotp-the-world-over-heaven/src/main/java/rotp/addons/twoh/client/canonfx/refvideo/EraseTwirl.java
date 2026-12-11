package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The erase and the light warp of the other overwrites (ADDENDUM-55 sections 10, 11, 11.1, 11.2; gate 06v3 / 09v2 and the
 * coordinator's 03:5x twist), pure. The picture is turned only in a small ellipse round the target, on the plane through
 * its centre (0.55 of its height) turned to the camera, half axes its half box plus 0.5 block (the light warp: 0.25): a
 * point at normalised radius r turns by max x strength x (1 - r)^power, exactly 0 at the edge, and samples a little
 * further out near the centre (the local pinch, slope 1 at the edge), so nothing outside moves and every source lies
 * inside. Pixels only move. The target shrinks to the centre in the body pass (collapseScale, ticks 3 to 10). The
 * decoration: two short purple arcs at the region's edge (ticks 2 to 9) and a pale violet glow with six motes from tick 10.
 * Every function is refvideo_proto's or refvideo_mock's of the same name.
 */
public final class EraseTwirl {
    public static final int ERASE_TICKS = 40;
    public static final double CENTRE = 0.55;
    public static final double WARP_IN = 3.0;
    public static final double WARP_PEAK = 10.0;
    public static final double WARP_CLOSE = 13.0;
    public static final double COLLAPSE_FROM = 3.0;
    public static final double COLLAPSE_TO = 10.0;
    public static final double GLOW_FROM = 10.0;
    public static final double GLOW_TO = 40.0;
    public static final double GLOW_RISE = 0.02;
    public static final int AFTERGLOW = 0xB9A2FF;
    public static final int AFTERGLOW_CORE = 0xE6DCFF;

    public static final double PAD = 0.5;
    public static final double MAX = 6.0;
    public static final int POWER = 3;
    public static final double PINCH = 1.5;
    public static final int BLUR_TAPS = 4;
    public static final double BLUR = 0.08;

    public static final double LIGHT_PAD = 0.25;
    public static final double LIGHT_TICKS = 8.0;
    public static final double LIGHT_STRENGTH = 0.45;
    public static final double LIGHT_MAX = 3.0;
    public static final int LIGHT_POWER = 2;

    public static final double ARC_FROM = 2.0;
    public static final double ARC_TO = 9.0;
    public static final int ARC_CORE = 0xF0D6FF;
    public static final int ARC_GLOW = 0xA040FF;
    public static final double ARC_FRONT = 0.45;
    public static final double GLOW_FRONT = 0.2;
    public static final double PX = 1.0 / 16.0;

    private EraseTwirl() {}

    static double smooth01(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return x * x * (3 - 2 * x);
    }

    /** 0..1: the twist's strength at tick t of an erase. */
    public static double warpStrength(double t) {
        if (t <= 0) {
            return 0.0;
        }
        if (t < WARP_IN) {
            return 0.4 * smooth01(t / WARP_IN);
        }
        if (t < WARP_PEAK) {
            return 0.4 + 0.6 * smooth01((t - WARP_IN) / (WARP_PEAK - WARP_IN));
        }
        if (t < WARP_CLOSE) {
            return 1.0 - smooth01((t - WARP_PEAK) / (WARP_CLOSE - WARP_PEAK));
        }
        return 0.0;
    }

    /** The target's size about the region's centre: 1 until tick 3, 0 at tick 10 (then it is not drawn). */
    public static double collapseScale(double t) {
        return 1.0 - smooth01((t - COLLAPSE_FROM) / (COLLAPSE_TO - COLLAPSE_FROM));
    }

    /** The light warp's strength at tick t: 0.45 x sin, over 8 ticks. */
    public static double lightStrength(double t) {
        return t > 0 && t < LIGHT_TICKS ? LIGHT_STRENGTH * Math.sin(Math.PI * t / LIGHT_TICKS) : 0.0;
    }

    /** The region's half axes for a body h high and w wide. */
    public static double[] radii(double h, double w, double pad) {
        return new double[] {0.5 * w + pad, 0.5 * h + pad};
    }

    /**
     * Where the point (x, y) of the plane (blocks from the centre) takes its colour from: {sx, sy, 1 inside / 0 outside};
     * outside the region the point itself. dphi: the realistic blur's extra turn, scaled like the twist.
     */
    public static double[] source(double x, double y, double rx, double ry, double strength, double dphi, double max,
                                  int power, double pinch) {
        double u = x / rx;
        double v = y / ry;
        double r = Math.hypot(u, v);
        if (r >= 1.0) {
            return new double[] {x, y, 0.0};
        }
        double q = 1.0 - r;
        double w = Math.pow(q, power);
        double phi = strength * max * w + dphi * w;
        double k = 1.0 + strength * pinch * q * q * q;
        double c = Math.cos(-phi);
        double s = Math.sin(-phi);
        return new double[] {(c * u - s * v) * k * rx, (s * u + c * v) * k * ry, 1.0};
    }

    /** A point of a body scaled toward the centre by k (the body pass's collapse, camera-relative or world). */
    public static void toward(float[] xyz, int at, float cx, float cy, float cz, float k) {
        xyz[at] = cx + (xyz[at] - cx) * k;
        xyz[at + 1] = cy + (xyz[at + 1] - cy) * k;
        xyz[at + 2] = cz + (xyz[at + 2] - cz) * k;
    }

    // ---------------------------------------------------------------------------------------------- decoration

    /** The lingering glow at tick t: its strength and six motes {dx, dy, dz, size} from the feet. */
    public record Glow(double strength, double[][] motes) {}

    public static Glow afterglow(long seed, double t) {
        if (t < GLOW_FROM || t >= GLOW_TO) {
            return new Glow(0.0, new double[0][]);
        }
        double u = (t - GLOW_FROM) / (GLOW_TO - GLOW_FROM);
        double e = Math.pow(1.0 - u, 1.5) * Math.min(1.0, (t - GLOW_FROM) / 2.0);
        double[][] motes = new double[6][];
        for (int k = 0; k < 6; k++) {
            CanonRandom r = RefSeeds.random(seed, 8, k);
            double a = r.f() * 2 * Math.PI;
            double d = 0.15 + 0.35 * r.f();
            double dy = 0.2 + 0.6 * r.f();
            double rise = GLOW_RISE * (t - GLOW_FROM) * (0.6 + 0.8 * r.f());
            double size = 0.5 + 0.5 * r.f();
            motes[k] = new double[] {Math.cos(a) * d, dy + rise, Math.sin(a) * d, size};
        }
        return new Glow(e, motes);
    }

    /** The tick's two arcs at the region's edge: polylines of plane points {x, y} (refvideo_proto.arcs3_at). */
    public static List<double[][]> arcs(long seed, double tick, double rx, double ry) {
        List<double[][]> out = new ArrayList<>(2);
        double ax = rx * 0.9;
        double ay = ry * 0.9;
        for (int m = 0; m < 2; m++) {
            CanonRandom r = RefSeeds.random(seed, 5, (long) tick, m);
            double a0 = r.f() * 2 * Math.PI;
            double mag = 0.6 + 1.4 * r.f();
            double a1 = a0 + mag * (r.f() < 0.5 ? 1 : -1);
            double fx = 0.6 + 0.4 * r.f();
            double fy = 0.6 + 0.4 * r.f();
            List<double[]> pts = new ArrayList<>();
            pts.add(new double[] {Math.cos(a0) * ax, Math.sin(a0) * ay});
            pts.add(new double[] {Math.cos(a1) * ax * fx, Math.sin(a1) * ay * fy});
            for (int level = 0; level < 3; level++) {
                List<double[]> next = new ArrayList<>();
                next.add(pts.get(0));
                for (int i = 0; i + 1 < pts.size(); i++) {
                    double[] a = pts.get(i);
                    double[] b = pts.get(i + 1);
                    double nx = -(b[1] - a[1]);
                    double ny = b[0] - a[0];
                    double f = (r.f() - 0.5) * (level == 0 ? 0.55 : 0.4);
                    next.add(new double[] {(a[0] + b[0]) / 2 + nx * f, (a[1] + b[1]) / 2 + ny * f});
                    next.add(b);
                }
                pts = next;
            }
            out.add(pts.toArray(new double[0][]));
        }
        return out;
    }

    /** An arc as texels: a one-texel pale core, every other texel a violet one below-right of it. */
    public static Long2IntLinkedOpenHashMap arcTexels(double[][] pts) {
        List<int[]> core = new ArrayList<>();
        for (int k = 0; k + 1 < pts.length; k++) {
            int ai = (int) Math.floor(pts[k][0] / PX);
            int aj = (int) Math.floor(pts[k][1] / PX);
            int bi = (int) Math.floor(pts[k + 1][0] / PX);
            int bj = (int) Math.floor(pts[k + 1][1] / PX);
            for (int[] q : MarkCracks.bresenham(ai, aj, bi, bj)) {
                int[] last = core.isEmpty() ? null : core.get(core.size() - 1);
                if (last == null || last[0] != q[0] || last[1] != q[1]) {
                    core.add(q);
                }
            }
        }
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        for (int n = 0; n < core.size(); n++) {
            if (n % 2 == 0) {
                out.put(MarkCracks.pack(core.get(n)[0] + 1, core.get(n)[1] - 1), ARC_GLOW);
            }
        }
        for (int[] q : core) {
            out.put(MarkCracks.pack(q[0], q[1]), ARC_CORE);
        }
        return out;
    }

    /** One classic draw: texels on a plane turned to the camera at a point (opaque). */
    public record Draw(Vec3 at, Long2IntLinkedOpenHashMap texels) {}

    /** The decoration's classic picture at tick t of an erase (refvideo_mock.erase3_frame, classic, deco). */
    public static List<Draw> draws(Vec3 feet, double h, double w, long seed, double t, Vector3f r, Vector3f u, Vector3f f) {
        List<Draw> out = new ArrayList<>();
        Vec3 c = feet.add(0.0, CENTRE * h, 0.0);
        if (t >= ARC_FROM && t < ARC_TO) {
            double[] rad = radii(h, w, PAD);
            Vec3 at = c.subtract(f.x() * ARC_FRONT, f.y() * ARC_FRONT, f.z() * ARC_FRONT);
            for (double[][] pts : arcs(seed, t, rad[0], rad[1])) {
                out.add(new Draw(at, arcTexels(pts)));
            }
        }
        Glow g = afterglow(seed, t);
        if (g.strength() > 0) {
            for (double[] m : g.motes()) {
                Long2IntLinkedOpenHashMap cells = new Long2IntLinkedOpenHashMap();
                int shift = (int) (m[0] * 50);
                double density = g.strength() * 1.2;
                if (RefSeeds.kept(shift, 0, density)) {
                    cells.put(MarkCracks.pack(0, 0), AFTERGLOW_CORE);
                }
                if (m[3] > 0.75) {
                    int[][] arms = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (int[] d : arms) {
                        if (RefSeeds.kept(d[0] + shift, d[1], density)) {
                            cells.put(MarkCracks.pack(d[0], d[1]), AFTERGLOW);
                        }
                    }
                }
                out.add(new Draw(feet.add(m[0], m[1], m[2]), cells));
            }
        }
        return out;
    }
}
