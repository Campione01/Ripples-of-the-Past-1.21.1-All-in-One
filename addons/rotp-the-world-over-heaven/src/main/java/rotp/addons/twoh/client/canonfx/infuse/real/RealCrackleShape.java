package rotp.addons.twoh.client.canonfx.infuse.real;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The infuse crackle's shapes (CANON-FX.md 12.4.8), pure. Two arcs crawl on the body's shell: an upright box round the
 * feet turned with the body, 0.03 block out (an upright body gets the torso's proportions, 0.55 w across and w/3 deep).
 * Each arc is drawn in the shell's own surface coordinates (s round the body, v up), so every kink lies on the surface
 * and shows; it may run round an edge onto the next side. Its route (where it starts, which way it runs, 0.25 to 0.45
 * long, two levels of kinks and a fork) holds for its 3 ticks; two finer levels change every tick, so it crawls. Every
 * level kinks for sure (0.35 to 1 x rough x the segment). The side is picked by how much of it the camera sees. The
 * second arc runs half a cycle behind the first. Three spark slots fire once a second each; a spark flies off the
 * surface on a curve under gravity and lives 6 ticks. Draw for draw the prototype (realfx_electric.crackle_arcs).
 */
public final class RealCrackleShape {
    public static final float SHELL_OUT = 0.03F;
    public static final int ARCS = 2;
    public static final float ARC_TICKS = 3.0F;
    public static final int LEVELS_COARSE = 2;
    public static final int LEVELS_FINE = 2;
    public static final double ROUGH_COARSE = 0.40;
    public static final double ROUGH_FINE = 0.32;
    public static final double ARC_MIN = 0.25;
    public static final double ARC_SPAN = 0.20;
    public static final int FORK_LEVELS = 3;
    public static final double FORK_ROUGH = 0.38;
    public static final int SPARK_SLOTS = 3;
    public static final float SPARK_PERIOD = 20.0F;
    public static final float SPARK_LIFE = 6.0F;
    public static final double SPARK_GRAVITY = 0.035;

    /** One arc in world coordinates: its path and fork with their intensities, its flicker, where its light sits. */
    public record Arc(double[][] path, float[] intensity, double[][] fork, float[] forkIntensity, float flick, double[] light) {}

    /** A spark's streak (4 points, tail to head) and how much of its life is left. */
    public record Spark(double[][] points, float left) {}

    public record Frame(List<Arc> arcs, List<Spark> sparks) {}

    /** The shell: side walls unrolled, s from 0 to P round the body. */
    static final class Shell {
        final double fx;
        final double fy;
        final double fz;
        final double ex;
        final double ez;
        final double h;
        final double lxx;
        final double lxz;
        final double lzx;
        final double lzz;
        final double[] start;
        final double[] length;
        final double[][] origin;
        final double[][] dir;
        final double[][] normal;
        final double perimeter;

        Shell(double fx, double fy, double fz, double yawDeg, double w, double h) {
            this.fx = fx;
            this.fy = fy;
            this.fz = fz;
            boolean upright = h >= 1.5 * w;
            ex = (upright ? 0.55 : 0.5) * w + SHELL_OUT;
            ez = (upright ? 1.0 / 3.0 : 0.5) * w + SHELL_OUT;
            this.h = h;
            double y = Math.toRadians(yawDeg);
            lxx = Math.cos(y);
            lxz = Math.sin(y);
            lzx = -Math.sin(y);
            lzz = Math.cos(y);
            start = new double[] {0.0, 2 * ex, 2 * ex + 2 * ez, 4 * ex + 2 * ez};
            length = new double[] {2 * ex, 2 * ez, 2 * ex, 2 * ez};
            origin = new double[][] {{-ex, -ez}, {ex, -ez}, {ex, ez}, {-ex, ez}};
            dir = new double[][] {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
            normal = new double[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            perimeter = 4 * (ex + ez);
        }

        int side(double s) {
            for (int i = 0; i < 3; i++) {
                if (s < start[i] + length[i]) {
                    return i;
                }
            }
            return 3;
        }

        double wrap(double s) {
            return s - Math.floor(s / perimeter) * perimeter;
        }

        double[] world(double s, double v) {
            s = wrap(s);
            int i = side(s);
            double k = Math.min(s - start[i], length[i]);
            double a = origin[i][0] + dir[i][0] * k;
            double b = origin[i][1] + dir[i][1] * k;
            return new double[] {fx + a * lxx + b * lzx, fy + v, fz + a * lxz + b * lzz};
        }

        double[] normal(double s) {
            int i = side(wrap(s));
            return new double[] {normal[i][0] * lxx + normal[i][1] * lzx, 0.0, normal[i][0] * lxz + normal[i][1] * lzz};
        }

        double[] tangent(double s) {
            int i = side(wrap(s));
            return new double[] {dir[i][0] * lxx + dir[i][1] * lzx, 0.0, dir[i][0] * lxz + dir[i][1] * lzz};
        }

        double[] weights(double ex0, double ey0, double ez0) {
            double[] out = new double[4];
            double sum = 0.0;
            for (int i = 0; i < 4; i++) {
                double[] c = world(start[i] + length[i] / 2, h / 2);
                double[] n = normal(start[i] + length[i] / 2);
                double vx = ex0 - c[0];
                double vy = ey0 - c[1];
                double vz = ez0 - c[2];
                double d = Math.max(Math.sqrt(vx * vx + vy * vy + vz * vz), 1e-9);
                out[i] = length[i] * h * Math.max(0.0, (n[0] * vx + n[1] * vy + n[2] * vz) / d);
                sum += out[i];
            }
            if (sum <= 1e-12) {
                for (int i = 0; i < 4; i++) {
                    out[i] = length[i] * h;
                }
            }
            return out;
        }

        static int pick(double[] weights, double f) {
            double tot = 0.0;
            for (double w : weights) {
                tot += w;
            }
            double acc = 0.0;
            for (int i = 0; i < weights.length; i++) {
                acc += weights[i];
                if (f * tot < acc) {
                    return i;
                }
            }
            return weights.length - 1;
        }
    }

    private RealCrackleShape() {}

    /** Midpoint displacement in (s, v): per segment three draws (where along, how far, which side). */
    static List<double[]> displace(List<double[]> pts, CanonRandom rng, int levels, double rough) {
        for (int level = 0; level < levels; level++) {
            List<double[]> out = new ArrayList<>(pts.size() * 2);
            out.add(pts.get(0));
            for (int i = 0; i + 1 < pts.size(); i++) {
                double[] a = pts.get(i);
                double[] b = pts.get(i + 1);
                double dx = b[0] - a[0];
                double dy = b[1] - a[1];
                double len = Math.hypot(dx, dy);
                double f1 = rng.f();
                double f2 = rng.f();
                double f3 = rng.f();
                double along = 0.5 + 0.25 * (f1 - 0.5);
                double amp = (0.35 + 0.65 * f2) * len * rough * (f3 < 0.5 ? -1.0 : 1.0);
                double inv = 1.0 / Math.max(len, 1e-9);
                out.add(new double[] {a[0] + dx * along - dy * inv * amp, a[1] + dy * along + dx * inv * amp});
                out.add(b);
            }
            pts = out;
        }
        return pts;
    }

    /**
     * The arcs and sparks on a body with feet at (fx, fy, fz), turned {@code yawDeg} (0 faces +z), {@code w} wide and
     * {@code h} tall, seen from (eyeX, eyeY, eyeZ), at time {@code t} (ticks), for the body's {@code seed}.
     */
    public static Frame at(double fx, double fy, double fz, double yawDeg, double w, double h, double eyeX, double eyeY,
                           double eyeZ, double t, long seed) {
        Shell sh = new Shell(fx, fy, fz, yawDeg, w, h);
        double[] wts = sh.weights(eyeX, eyeY, eyeZ);
        List<Arc> arcs = new ArrayList<>(ARCS);
        for (int a = 0; a < ARCS; a++) {
            long cyc = (long) Math.floor((t + a * ARC_TICKS / 2.0) / ARC_TICKS);
            CanonRandom rng = new CanonRandom(seed + cyc * 17 + a * 7919L);
            int side = Shell.pick(wts, rng.f());
            double s0 = sh.start[side] + sh.length[side] * (0.1 + 0.8 * rng.f());
            double v0 = h * (0.15 + 0.72 * rng.f());
            double length = ARC_MIN + ARC_SPAN * rng.f();
            double theta = (rng.f() * 2.0 - 1.0) * 1.2;
            double sgn = rng.f() < 0.5F ? 1.0 : -1.0;
            double s1 = s0 + length * Math.sin(theta);
            double v1 = Math.min(Math.max(v0 + sgn * length * Math.cos(theta), 0.05 * h), 0.97 * h);
            List<double[]> coarse = displace(new ArrayList<>(List.of(new double[] {s0, v0}, new double[] {s1, v1})), rng,
                    LEVELS_COARSE, ROUGH_COARSE);
            List<double[]> fine = displace(coarse, new CanonRandom(seed * 7 + a * 131L + (long) Math.floor(t) * 13),
                    LEVELS_FINE, ROUGH_FINE);
            int j = 1 + (int) (rng.f() * (coarse.size() - 2));
            double[] before = coarse.get(j - 1);
            double[] after = coarse.get(j + 1);
            double turn = 0.45 + 0.45 * rng.f();
            double ang = Math.atan2(after[1] - before[1], after[0] - before[0]) + turn * (rng.f() < 0.5F ? 1.0 : -1.0);
            double fl = length * (0.35 + 0.2 * rng.f());
            double[] root = coarse.get(j);
            double[] tip = {root[0] + fl * Math.cos(ang), root[1] + fl * Math.sin(ang)};
            List<double[]> fork = displace(new ArrayList<>(List.of(root, tip)), rng, FORK_LEVELS, FORK_ROUGH);
            float flick = 0.7F + 0.3F * (float) Math.floorMod((long) Math.floor(t * 3) + a, 2L);
            double[] mid = fine.get(fine.size() / 2);
            double[] lp = sh.world(mid[0], mid[1]);
            double[] ln = sh.normal(mid[0]);
            double[] light = {lp[0] + ln[0] * 0.1, lp[1] + ln[1] * 0.1, lp[2] + ln[2] * 0.1};
            float[] in = new float[fine.size()];
            java.util.Arrays.fill(in, 1.0F);
            float[] fin = new float[fork.size()];
            for (int i = 0; i < fin.length; i++) {
                fin[i] = (float) (0.7 * (1.0 - i / (double) (fin.length - 1)));
            }
            arcs.add(new Arc(toWorld(sh, fine), in, toWorld(sh, fork), fin, flick, light));
        }
        List<Spark> sparks = new ArrayList<>(SPARK_SLOTS);
        for (int i = 0; i < SPARK_SLOTS; i++) {
            double phase = i * SPARK_PERIOD / (double) SPARK_SLOTS;
            long k = (long) Math.floor((t - phase) / SPARK_PERIOD);
            double tau = t - (k * SPARK_PERIOD + phase);
            if (tau >= SPARK_LIFE) {
                continue;
            }
            CanonRandom rng = new CanonRandom(seed * 31 + i * 131L + k * 977);
            int side = Shell.pick(wts, rng.f());
            double s = sh.start[side] + sh.length[side] * (0.1 + 0.8 * rng.f());
            double v = h * (0.2 + 0.65 * rng.f());
            double[] p0 = sh.world(s, v);
            double[] n = sh.normal(s);
            double[] tg = sh.tangent(s);
            double out = 0.05 + 0.05 * rng.f();
            double across = (rng.f() - 0.5) * 0.08;
            double up = 0.03 + 0.06 * rng.f();
            double vx = n[0] * out + tg[0] * across;
            double vy = n[1] * out + tg[1] * across + up;
            double vz = n[2] * out + tg[2] * across;
            double u0 = Math.max(0.0, tau - 1.0);
            double[][] pts = new double[4][];
            for (int q = 0; q < 4; q++) {
                double u = u0 + (tau - u0) * q / 3.0;
                pts[q] = new double[] {p0[0] + vx * u, p0[1] + vy * u - 0.5 * SPARK_GRAVITY * u * u, p0[2] + vz * u};
            }
            sparks.add(new Spark(pts, (float) (1.0 - tau / SPARK_LIFE)));
        }
        return new Frame(arcs, sparks);
    }

    private static double[][] toWorld(Shell sh, List<double[]> pts) {
        double[][] out = new double[pts.size()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = sh.world(pts.get(i)[0], pts.get(i)[1]);
        }
        return out;
    }
}
