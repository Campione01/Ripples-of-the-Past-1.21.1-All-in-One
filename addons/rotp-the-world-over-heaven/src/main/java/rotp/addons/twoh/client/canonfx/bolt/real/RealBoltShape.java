package rotp.addons.twoh.client.canonfx.bolt.real;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.bolt.BoltShape;

/**
 * The realistic bolt's channel (CANON-FX.md 12.4.1), pure, relative to the ground point: the classic route (the same
 * seed, the same node every 5 blocks as {@code BoltShape}) made fractal by 5 levels of midpoint displacement; three
 * branches 30 to 70 blocks up with two twigs each; three short forks low on the channel. A restrike keeps the channel and
 * grows new branches, twigs and forks. Draw for draw the prototype's order (realfx_items.bolt_channel), so a seed gives
 * the same picture as the stills.
 */
public final class RealBoltShape {
    public static final int SEGMENTS = 16;
    public static final double STEP = 5.0;
    public static final double MAX_OFFSET = 5.0;
    public static final int LEVELS = 5;
    public static final double ROUGH = 0.20;
    public static final int BRANCHES = 3;
    public static final int BRANCH_LEVELS = 4;
    public static final double BRANCH_ROUGH = 0.24;
    public static final int TWIGS = 2;
    public static final int TWIG_LEVELS = 3;
    public static final double TWIG_ROUGH = 0.28;
    public static final int FORKS = 3;
    public static final int FORK_LEVELS = 3;
    public static final double FORK_ROUGH = 0.30;

    /** A path of points (x, y, z relative to the ground point) and the intensity at each. */
    public record Path(double[][] points, float[] intensity) {}

    private RealBoltShape() {}

    /**
     * The classic route's 17 nodes: the jogs snapped to the 1/16 grid, within 5 blocks of the axis; in single precision
     * as {@code BoltShape} does them, so both versions take the same route for every seed.
     */
    public static double[][] nodes(long seed) {
        return nodes(seed, 0.0F, 0.0F);
    }

    /** The nodes of a slanted bolt: each leans toward its sky end as the classic one does ({@code BoltShape.slant}). */
    public static double[][] nodes(long seed, float skyOffsetX, float skyOffsetZ) {
        CanonRandom rng = new CanonRandom(seed);
        double[][] out = new double[SEGMENTS + 1][];
        out[0] = new double[] {0.0, 0.0, 0.0};
        float ox = 0.0F;
        float oz = 0.0F;
        for (int i = 1; i <= SEGMENTS; i++) {
            ox = clamp(ox + CanonRandom.snap((rng.f() - 0.5F) * 3.0F));
            oz = clamp(oz + CanonRandom.snap((rng.f() - 0.5F) * 3.0F));
            out[i] = new double[] {ox + BoltShape.slant(skyOffsetX, i), i * STEP, oz + BoltShape.slant(skyOffsetZ, i)};
        }
        return out;
    }

    /**
     * Midpoint displacement: each level puts a point off the middle of every segment, perpendicular to it, by (0.4 to 1.0)
     * x rough x its length; per segment three draws for the direction, then one for the amount.
     */
    public static List<double[]> subdivide(List<double[]> pts, CanonRandom rng, int levels, double rough) {
        for (int level = 0; level < levels; level++) {
            List<double[]> out = new ArrayList<>(pts.size() * 2);
            out.add(pts.get(0));
            for (int i = 0; i + 1 < pts.size(); i++) {
                double[] a = pts.get(i);
                double[] b = pts.get(i + 1);
                double vx = b[0] - a[0];
                double vy = b[1] - a[1];
                double vz = b[2] - a[2];
                double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
                double rx = rng.f() - 0.5;
                double ry = rng.f() - 0.5;
                double rz = rng.f() - 0.5;
                double inv = 1.0 / Math.max(len, 1e-9);
                double dx = vx * inv;
                double dy = vy * inv;
                double dz = vz * inv;
                double along = rx * dx + ry * dy + rz * dz;
                rx -= dx * along;
                ry -= dy * along;
                rz -= dz * along;
                double nr = Math.sqrt(rx * rx + ry * ry + rz * rz);
                if (nr > 1e-6) {
                    rx /= nr;
                    ry /= nr;
                    rz /= nr;
                } else {
                    rx = 0.0;
                    ry = 0.0;
                    rz = 0.0;
                }
                double amp = (0.4 + 0.6 * rng.f()) * len * rough;
                out.add(new double[] {(a[0] + b[0]) / 2 + rx * amp, (a[1] + b[1]) / 2 + ry * amp, (a[2] + b[2]) / 2 + rz * amp});
                out.add(b);
            }
            pts = out;
        }
        return pts;
    }

    /** The main channel, then per branch the branch and its two twigs, then the three low forks. */
    public static List<Path> channel(long seed, int restrike) {
        return channel(seed, restrike, 0.0F, 0.0F);
    }

    public static List<Path> channel(long seed, int restrike, float skyOffsetX, float skyOffsetZ) {
        List<double[]> start = new ArrayList<>(List.of(nodes(seed, skyOffsetX, skyOffsetZ)));
        List<double[]> main = subdivide(start, new CanonRandom(seed * 7919 + 1), LEVELS, ROUGH);
        List<Path> paths = new ArrayList<>(1 + BRANCHES * (1 + TWIGS) + FORKS);
        paths.add(new Path(main.toArray(new double[0][]), constant(main.size(), 1.0F)));
        int per = 1 << LEVELS;
        CanonRandom brng = new CanonRandom(seed * 31 + 7 + restrike * 1013L);
        for (int b = 0; b < BRANCHES; b++) {
            int k = 6 + (int) (brng.f() * 9);
            double sx = brng.f() < 0.5F ? 1.0 : -1.0;
            double sz = brng.f() < 0.5F ? 1.0 : -1.0;
            double[] s = main.get(k * per);
            double dxr = sx * (0.5 + 0.6 * brng.f());
            double dzr = sz * (0.25 + 0.5 * brng.f());
            double[] d = unit(dxr, -1.0, dzr);
            double length = 6.0 + 6.0 * brng.f();
            List<double[]> ctrl = new ArrayList<>(4);
            for (int j = 0; j < 4; j++) {
                ctrl.add(add(s, d, length * j / 3.0));
            }
            List<double[]> br = subdivide(ctrl, new CanonRandom(seed * 131 + b * 17L + restrike * 977L), BRANCH_LEVELS,
                    BRANCH_ROUGH);
            int n = br.size();
            float[] bi = new float[n];
            for (int j = 0; j < n; j++) {
                bi[j] = (float) (0.55 * Math.pow(1.0 - j / (double) (n - 1), 0.8));
            }
            paths.add(new Path(br.toArray(new double[0][]), bi));
            for (int tw = 0; tw < TWIGS; tw++) {
                int j0 = (int) ((0.25 + 0.5 * brng.f()) * (n - 1));
                double[] side = unit(-d[2], 0.0, d[0]);
                double sgn = brng.f() < 0.5F ? 1.0 : -1.0;
                double[] td = unit(d[0] * 0.6 + side[0] * sgn * 0.8, d[1] * 0.6 + side[1] * sgn * 0.8 - 0.3,
                        d[2] * 0.6 + side[2] * sgn * 0.8);
                double tl = 1.5 + 1.5 * brng.f();
                double[] from = br.get(j0);
                List<double[]> twig = subdivide(new ArrayList<>(List.of(from, add(from, td, tl))),
                        new CanonRandom(seed * 733 + b * 29L + tw * 3L + restrike * 61L), TWIG_LEVELS, TWIG_ROUGH);
                int m = twig.size();
                double base = 0.55 * Math.pow(1.0 - j0 / (double) (n - 1), 0.8) * 0.55;
                float[] ti = new float[m];
                for (int j = 0; j < m; j++) {
                    ti[j] = (float) (base * (1.0 - j / (double) (m - 1)));
                }
                paths.add(new Path(twig.toArray(new double[0][]), ti));
            }
        }
        CanonRandom frng = new CanonRandom(seed * 53 + 11 + restrike * 7L);
        for (int f = 0; f < FORKS; f++) {
            int j = (int) ((0.12 + 0.55 * frng.f()) * per * 3);
            double az = frng.f() * 2 * Math.PI;
            double dx = Math.cos(az) * 0.9;
            double dy = -0.55 - 0.3 * frng.f();
            double dz = Math.sin(az) * 0.9;
            double[] d = unit(dx, dy, dz);
            double tl = 2.0 + 2.5 * frng.f();
            double[] from = main.get(j);
            List<double[]> fork = subdivide(new ArrayList<>(List.of(from, add(from, d, tl))),
                    new CanonRandom(seed * 389 + f * 7L + restrike * 113L), FORK_LEVELS, FORK_ROUGH);
            int m = fork.size();
            float[] fi = new float[m];
            for (int i = 0; i < m; i++) {
                fi[i] = (float) (0.5 * Math.pow(1.0 - i / (double) (m - 1), 0.7));
            }
            paths.add(new Path(fork.toArray(new double[0][]), fi));
        }
        return paths;
    }

    /** Every fourth point of a path and its last: the coarse path the glow and the medium follow. */
    public static int[] coarse(int size) {
        int n = (size - 1) / 4 + 1 + ((size - 1) % 4 != 0 ? 1 : 0);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = Math.min(i * 4, size - 1);
        }
        return out;
    }

    private static float clamp(float v) {
        return Math.max((float) -MAX_OFFSET, Math.min((float) MAX_OFFSET, v));
    }

    private static float[] constant(int n, float v) {
        float[] out = new float[n];
        java.util.Arrays.fill(out, v);
        return out;
    }

    private static double[] unit(double x, double y, double z) {
        double l = Math.max(Math.sqrt(x * x + y * y + z * z), 1e-12);
        return new double[] {x / l, y / l, z / l};
    }

    private static double[] add(double[] p, double[] d, double k) {
        return new double[] {p[0] + d[0] * k, p[1] + d[1] * k, p[2] + d[2] * k};
    }
}
