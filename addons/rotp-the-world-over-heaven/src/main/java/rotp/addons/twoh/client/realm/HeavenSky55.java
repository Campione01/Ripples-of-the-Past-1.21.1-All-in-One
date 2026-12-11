package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.List;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The realm sky's additions, the part done on the CPU each frame (ADDENDUM-55 section 4; REALM-FX.md 11.2): meteors on
 * arcs and purple sky lightning, scheduled from the session's seed so every client in one realm sees the same ones at the
 * same game time; the star's ray table and the debris pieces at this frame's time. All packed into heaven_paint's data
 * texture (Sampler4) after the floor marks; heaven_sky55.glsl draws them. The numbers come from integer hashes only, the
 * same as the prototype (realm/tools/realm55_sky.py: meteor_at, lightning_at, bolt_polylines, ray_table, debris_piece,
 * debris_center, session_seed), so the shader does no per-frame bookkeeping per pixel.
 */
@OnlyIn(Dist.CLIENT)
public final class HeavenSky55 {
    static final int METEOR_BASE = 64;
    static final int METEORS = 3;
    static final int BOLT_BASE = 76;
    static final int BOLTS = 2;
    static final int BOLT_TEXELS = 52;
    static final int BOLT_POINTS = 84;
    static final int PATHS = 4;
    static final int RAY_BASE = 180;
    static final int RAYS = 18;
    static final int DEBRIS_BASE = 200;
    static final int DEBRIS_TEXELS = 9;
    static final int DEBRIS_RING = 12;
    static final int DEBRIS_FAR = 10;
    /** Data texels the sky needs: floor marks 0..47, meteors 64..75, bolts 76..179, rays 180..197, debris 200..397. */
    public static final int TEXELS = DEBRIS_BASE + (DEBRIS_RING + DEBRIS_FAR) * DEBRIS_TEXELS;

    static final double DEG = Math.PI / 180.0;
    static final double CELL = 0.2 * DEG;
    static final double TH_D = 4.0 * DEG;
    static final double W_DEBRIS = 2.0 * Math.PI / 300.0;
    static final double METEOR_SLOT = 4.5;
    static final double METEOR_P = 0.8;
    static final double METEOR_AFTER = 0.9;
    static final double LIGHT_SLOT = 3.0;
    static final double LIGHT_P = 0.55;
    static final double STAR_YAW = 180.0;
    static final double STAR_EL = 20.0;
    static final float[] FLICKER = {1.0F, 0.35F, 0.9F, 0.6F, 0.3F, 0.12F};
    static final double[] S_DIR = direction(STAR_YAW, STAR_EL);
    static final double[][] S_BASIS = basis(S_DIR);

    /** ADDENDUM-59: false for the first version of the realm (no absorbed corpse part): no dark sun. */
    private static boolean evolved = true;

    private HeavenSky55() {}

    /** Interface stub until RealmFxPayload carries the field (the realm backend lane); evolved until then. */
    public static void setEvolved(boolean value) {
        evolved = value;
    }

    public static boolean evolved() {
        return evolved;
    }

    /** The prototype's hash2 (and heaven_static.glsl's): 0..1. */
    static double hash2(int ix, int iy, int seed) {
        int h = ix * 374761393 + iy * 668265263 + seed * 2147483647;
        h = (h ^ (h >>> 13)) * 1274126177;
        h = h ^ (h >>> 16);
        return (h & 0xFFFFFF) / 16777216.0;
    }

    /** hash2(key, n, seed) for n = 0, 1, 2, ... (the prototype's HStream). */
    static final class Stream {
        private final int seed;
        private final int key;
        private int n;

        Stream(int seed, int key) {
            this.seed = seed;
            this.key = key;
        }

        double f() {
            return hash2(key, n++, seed);
        }

        double uniform(double a, double b) {
            return a + (b - a) * f();
        }

        /** lo <= result < hi */
        int integer(int lo, int hi) {
            return lo + Math.min(hi - lo - 1, (int) ((hi - lo) * f()));
        }
    }

    /** One session's seed, 0 .. 2^24 - 1, from what every client gets from the server. */
    public static int sessionSeed(double arenaX, double arenaZ, long startGameTime) {
        int ix = (int) Math.floor(arenaX);
        int iz = (int) Math.floor(arenaZ);
        int lo = (int) (startGameTime & 0xFFFFFFL);
        int hi = (int) ((startGameTime >> 24) & 0xFFFFFFL);
        return (int) (hash2(ix, iz + 31 * hi, lo) * (1 << 24));
    }

    static double[] direction(double yawDeg, double elDeg) {
        double y = Math.toRadians(yawDeg);
        double e = Math.toRadians(elDeg);
        return new double[] {-Math.sin(y) * Math.cos(e), Math.sin(e), Math.cos(y) * Math.cos(e)};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static double[] scale(double[] a, double k) {
        return new double[] {a[0] * k, a[1] * k, a[2] * k};
    }

    static double[] add(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static double[] normalize(double[] a) {
        return scale(a, 1.0 / Math.sqrt(dot(a, a)));
    }

    /** Tangent basis at c: e1 to the right, e2 up. */
    static double[][] basis(double[] c) {
        double[] x = cross(c, new double[] {0.0, 1.0, 0.0});
        double n = Math.sqrt(dot(x, x));
        double[] e1 = n < 1e-6 ? new double[] {1.0, 0.0, 0.0} : scale(x, 1.0 / n);
        return new double[][] {e1, cross(e1, c)};
    }

    // ---- meteors ----

    record Meteor(double start, double dur, double[] a, double[] f1, double[] f2, double rho, double dphi, double sgn) {}

    /** The meteor of slot i, or null: an arc of a small circle, 55-80 degrees, 1.0-1.5 s, kept 5 degrees up. */
    static Meteor meteor(int seed, int i) {
        if (hash2(i, 0, seed) >= METEOR_P) {
            return null;
        }
        double start = i * METEOR_SLOT + 3.0 * hash2(i, 1, seed);
        double[] p0 = direction(360.0 * hash2(i, 2, seed), 28.0 + 30.0 * hash2(i, 3, seed));
        double[][] b = basis(p0);
        double head = Math.toRadians(-(6.0 + 30.0 * hash2(i, 4, seed)));
        if (hash2(i, 9, seed) < 0.5) {
            head = Math.PI - head;
        }
        double[] t0 = add(scale(b[0], Math.cos(head)), scale(b[1], Math.sin(head)));
        double[] b0 = cross(p0, t0);
        double rho = Math.toRadians(55.0 + 20.0 * hash2(i, 5, seed));
        double side = hash2(i, 6, seed) < 0.5 ? 1.0 : -1.0;
        double[] a = normalize(add(scale(p0, Math.cos(rho)), scale(b0, Math.sin(rho) * side)));
        double[] f1 = normalize(add(p0, scale(a, -dot(p0, a))));
        double[] f2 = cross(a, f1);
        double sgn = dot(t0, f2) > 0.0 ? 1.0 : -1.0;
        double length = Math.toRadians(55.0 + 25.0 * hash2(i, 7, seed));
        double dur = 1.0 + 0.5 * hash2(i, 8, seed);
        double dphi = length / Math.sin(rho);
        for (int k = 0; k < 8; k++) {
            double ph = sgn * dphi;
            double endY = Math.cos(rho) * a[1] + Math.sin(rho) * (Math.cos(ph) * f1[1] + Math.sin(ph) * f2[1]);
            if (endY > Math.sin(Math.toRadians(5.0))) {
                break;
            }
            dphi *= 0.8;
            dur *= 0.85;
        }
        return new Meteor(start, dur, a, f1, f2, rho, dphi, sgn);
    }

    static List<Meteor> meteorsLive(int seed, double t) {
        int i0 = (int) Math.floor(t / METEOR_SLOT);
        List<Meteor> out = new ArrayList<>();
        for (int i = i0 - 1; i <= i0; i++) {
            if (i < 0) {
                continue;
            }
            Meteor m = meteor(seed, i);
            if (m != null && m.start() <= t && t <= m.start() + m.dur() + METEOR_AFTER) {
                out.add(m);
            }
        }
        return out;
    }

    // ---- lightning ----

    record Bolt(double start, double[] c, double length, List<double[][]> paths, int index, int seed) {}

    /** The lightning of slot i, or null: a main channel of 9 points and three branches, from the session's stream. */
    static Bolt bolt(int seed, int i) {
        int s = seed + 1;
        if (hash2(i, 0, s) >= LIGHT_P) {
            return null;
        }
        double start = i * LIGHT_SLOT + 2.0 * hash2(i, 1, s);
        double yaw = hash2(i, 2, s) < 0.6 ? STAR_YAW + (hash2(i, 3, s) - 0.5) * 80.0 : 360.0 * hash2(i, 3, s);
        double el = 6.0 + 22.0 * hash2(i, 4, s);
        double length = (12.0 + 14.0 * hash2(i, 5, s)) * DEG;
        Stream rng = new Stream(seed + 2, i);
        int n = 9;
        double[][] main = new double[n][2];
        double acc = 0.0;
        for (int j = 0; j < n; j++) {
            acc += rng.uniform(-1.0, 1.0) * DEG * 1.4;
            main[j][0] = acc;
            main[j][1] = length / 2 - length * j / (n - 1);
        }
        double x0 = main[0][0];
        for (int j = 0; j < n; j++) {
            main[j][0] -= x0;
        }
        List<double[][]> paths = new ArrayList<>();
        paths.add(main);
        for (int b = 0; b < 3; b++) {
            int k = rng.integer(2, n - 3);
            int m2 = rng.integer(3, 5);
            double[][] pts = new double[m2 + 1][2];
            double bx = main[k][0];
            double by = main[k][1];
            pts[0][0] = bx;
            pts[0][1] = by;
            for (int j = 1; j <= m2; j++) {
                bx += rng.uniform(0.3, 1.4) * DEG * (b % 2 == 0 ? 1 : -1);
                by -= rng.uniform(0.6, 1.6) * DEG;
                pts[j][0] = bx;
                pts[j][1] = by;
            }
            paths.add(pts);
        }
        return new Bolt(start, direction(yaw, el), length, paths, i, seed);
    }

    record LiveBolt(Bolt bolt, float flicker) {}

    static List<LiveBolt> boltsLive(int seed, double t) {
        int i0 = (int) Math.floor(t / LIGHT_SLOT);
        List<LiveBolt> out = new ArrayList<>();
        for (int i = i0 - 1; i <= i0; i++) {
            if (i < 0) {
                continue;
            }
            Bolt b = bolt(seed, i);
            if (b != null && b.start() <= t && t < b.start() + FLICKER.length / 20.0) {
                out.add(new LiveBolt(b, FLICKER[(int) ((t - b.start()) * 20.0)]));
            }
        }
        return out;
    }

    /** What is uploaded per path: classic, the corners of the block staircase in whole cells (radians); real, the paths
     * refined twice by midpoint displacement (one stream per bolt, paths in order). */
    static List<double[][]> polylines(Bolt b, boolean real) {
        List<double[][]> out = new ArrayList<>();
        if (!real) {
            for (double[][] path : b.paths()) {
                List<double[]> corners = new ArrayList<>();
                for (int j = 0; j + 1 < path.length; j++) {
                    double cx0 = Math.rint(path[j][0] / CELL);
                    double cy0 = Math.rint(path[j][1] / CELL);
                    double cx1 = Math.rint(path[j + 1][0] / CELL);
                    double cy1 = Math.rint(path[j + 1][1] / CELL);
                    double mid = Math.floorDiv((long) cy0 + (long) cy1, 2L);
                    double[][] seq = {{cx0, cy0}, {cx0, mid}, {cx0, mid}, {cx1, mid}, {cx1, mid}, {cx1, cy1}};
                    for (double[] q : seq) {
                        double[] last = corners.isEmpty() ? null : corners.get(corners.size() - 1);
                        if (last == null || last[0] != q[0] || last[1] != q[1]) {
                            corners.add(q);
                        }
                    }
                }
                double[][] poly = new double[corners.size()][];
                for (int j = 0; j < poly.length; j++) {
                    poly[j] = new double[] {corners.get(j)[0] * CELL, corners.get(j)[1] * CELL};
                }
                out.add(poly);
            }
            return out;
        }
        Stream rng = new Stream(b.seed() + 3, b.index());
        for (double[][] path : b.paths()) {
            List<double[]> pts = new ArrayList<>(List.of(path));
            double amp = 0.32;
            for (int level = 0; level < 2; level++) {
                List<double[]> next = new ArrayList<>();
                next.add(pts.get(0));
                for (int j = 0; j + 1 < pts.size(); j++) {
                    double[] a = pts.get(j);
                    double[] c = pts.get(j + 1);
                    double dvx = c[0] - a[0];
                    double dvy = c[1] - a[1];
                    double k = rng.uniform(-amp, amp);
                    next.add(new double[] {(a[0] + c[0]) / 2 - dvy * k, (a[1] + c[1]) / 2 + dvx * k});
                    next.add(c);
                }
                pts = next;
                amp *= 0.6;
            }
            out.add(pts.toArray(new double[0][]));
        }
        return out;
    }

    // ---- the star's rays and the debris at time t ----

    /** Ray k at time t: {phi, length, half-width in cells}. */
    static double[] ray(int k, double t) {
        boolean major = k % 3 == 0;
        double phi = 2.0 * Math.PI * k / RAYS + (hash2(k, 0, 7) - 0.5) * 0.35;
        double len = TH_D * (major ? 2.0 + 0.8 * hash2(k, 1, 7) : 0.9 + 0.8 * hash2(k, 1, 7));
        double rate = 0.25 + 0.35 * hash2(k, 2, 7);
        double phase = 6.283 * hash2(k, 3, 7);
        return new double[] {phi, len * (0.85 + 0.15 * Math.sin(t * rate * 6.283 + phase)), major ? 1.0 : 0.55};
    }

    /** Debris piece k at time t, as uploaded: centre, cone, basis, size, flattening, turn, toward-star, vertices. */
    record Piece(double[] centre, double cosLimit, double[] e1, double[] e2, double size, double flat, double cos,
                 double sin, int n, boolean ring, double tx, double ty, double[] ang, double[] rad) {}

    static Piece piece(int k, double t) {
        int sd = 91;
        boolean ring = k < DEBRIS_RING;
        double size;
        double spin;
        double[] centre;
        if (ring) {
            double th = (10.0 + 14.0 * hash2(k, 0, sd)) * DEG;
            double ph = 2.0 * Math.PI * hash2(k, 1, sd) + W_DEBRIS * t;
            size = (0.55 + 1.05 * hash2(k, 2, sd)) * DEG;
            spin = (hash2(k, 6, sd) - 0.5) * 0.1;
            centre = add(scale(S_DIR, Math.cos(th)), scale(add(scale(S_BASIS[0], Math.cos(ph)), scale(S_BASIS[1], Math.sin(ph))),
                    Math.sin(th)));
        } else {
            size = (0.3 + 0.55 * hash2(k, 2, sd)) * DEG;
            spin = (hash2(k, 6, sd) - 0.5) * 0.08;
            double bob = 2.0 * Math.PI * hash2(k, 7, sd);
            centre = direction(STAR_YAW + 55.0 + 250.0 * hash2(k, 0, sd), 3.0 + 23.0 * hash2(k, 1, sd)
                    + 0.25 * Math.sin(0.3 * t + bob));
        }
        int n = 5 + (int) (3.0 * hash2(k, 3, sd));
        double flat = 0.45 + 0.35 * hash2(k, 4, sd);
        double a = 2.0 * Math.PI * hash2(k, 5, sd) + spin * t;
        double[][] e = basis(centre);
        double sc = dot(S_DIR, centre);
        double sx = dot(S_DIR, e[0]) / Math.max(sc, 1e-3);
        double sy = dot(S_DIR, e[1]) / Math.max(sc, 1e-3);
        if (sc < 0.2) {
            sx = 0.0;
            sy = 1.0;
        }
        double l = Math.hypot(sx, sy);
        if (l == 0.0) {
            l = 1.0;
        }
        sx /= l;
        sy /= l;
        double ca = Math.cos(a);
        double sa = Math.sin(a);
        double[] ang = new double[n];
        double[] rad = new double[n];
        for (int j = 0; j < n; j++) {
            ang[j] = 2.0 * Math.PI * (j + 0.15 + 0.7 * hash2(k, j, sd + 2)) / n;
            rad[j] = (0.55 + 0.45 * hash2(k, j, sd + 4)) * size;
        }
        return new Piece(centre, Math.cos(size * 1.6 + 1.0 * DEG), e[0], e[1], size, flat, ca, sa, n, ring,
                ca * sx + sa * sy, -sa * sx + ca * sy, ang, rad);
    }

    // ---- packing ----

    private static void texel(float[] data, int i, double a, double b, double c, double d) {
        data[i * 4] = (float) a;
        data[i * 4 + 1] = (float) b;
        data[i * 4 + 2] = (float) c;
        data[i * 4 + 3] = (float) d;
    }

    /**
     * Packs this frame's sky additions into data (texels METEOR_BASE .. TEXELS - 1; the floor marks below are kept):
     * the live meteors and bolts at {@code stay} seconds into the session, the rays and debris at the paint's
     * {@code time} (its Time uniform). The first version of the realm (not evolved) has no debris orbiting the star.
     * Only the debris pieces that can show are packed: those whose cone meets the view (forward {@code look}, the
     * corner's angle {@code halfAngle}) or its mirror in the glass; the ring's first, then the far ones.
     * Returns {meteors, bolts, debris, of which ring}.
     */
    public static int[] pack(int seed, double stay, double time, boolean real, boolean evolved, double[] look,
                             double halfAngle, float[] data) {
        int meteors = 0;
        for (Meteor m : meteorsLive(seed, stay)) {
            if (meteors == METEORS) {
                break;
            }
            int base = METEOR_BASE + meteors * 4;
            texel(data, base, m.a()[0], m.a()[1], m.a()[2], m.rho());
            texel(data, base + 1, m.f1()[0], m.f1()[1], m.f1()[2], m.dphi());
            texel(data, base + 2, m.f2()[0], m.f2()[1], m.f2()[2], m.sgn());
            texel(data, base + 3, stay - m.start(), m.dur(), Math.cos(m.rho() + DEG), Math.cos(m.rho() - DEG));
            meteors++;
        }
        int bolts = 0;
        for (LiveBolt lb : boltsLive(seed, stay)) {
            if (bolts == BOLTS) {
                break;
            }
            Bolt b = lb.bolt();
            int base = BOLT_BASE + bolts * BOLT_TEXELS;
            double[][] e = basis(b.c());
            texel(data, base, b.c()[0], b.c()[1], b.c()[2], lb.flicker());
            texel(data, base + 1, e[0][0], e[0][1], e[0][2], b.length());
            texel(data, base + 2, e[1][0], e[1][1], e[1][2], Math.cos(b.length() * 0.9 + 14.0 * DEG));
            List<double[][]> polys = polylines(b, real);
            float[] counts = new float[PATHS];
            int at = 0;
            for (int p = 0; p < Math.min(PATHS, polys.size()); p++) {
                double[][] poly = polys.get(p);
                int n = Math.min(poly.length, BOLT_POINTS - at);
                counts[p] = n;
                double x0 = Double.MAX_VALUE;
                double y0 = Double.MAX_VALUE;
                double x1 = -Double.MAX_VALUE;
                double y1 = -Double.MAX_VALUE;
                for (int j = 0; j < n; j++) {
                    int t = base + 8 + (at + j) / 2;
                    int o = (at + j) % 2 * 2;
                    data[t * 4 + o] = (float) poly[j][0];
                    data[t * 4 + o + 1] = (float) poly[j][1];
                    x0 = Math.min(x0, poly[j][0]);
                    y0 = Math.min(y0, poly[j][1]);
                    x1 = Math.max(x1, poly[j][0]);
                    y1 = Math.max(y1, poly[j][1]);
                }
                texel(data, base + 4 + p, x0, y0, x1, y1);
                at += n;
            }
            texel(data, base + 3, counts[0], counts[1], counts[2], counts[3]);
            bolts++;
        }
        for (int k = 0; k < RAYS; k++) {
            double[] r = ray(k, time);
            texel(data, RAY_BASE + k, r[0], r[1], r[2], 0.0);
        }
        int debris = 0;
        int ring = 0;
        double[] mirror = {look[0], -look[1], look[2]};
        for (int k = 0; k < DEBRIS_RING + DEBRIS_FAR; k++) {
            if (k < DEBRIS_RING && !evolved) {
                continue;
            }
            Piece p = piece(k, time);
            double reach = Math.min(Math.PI, halfAngle + Math.acos(Math.max(-1.0, Math.min(1.0, p.cosLimit()))) + 2.0 * DEG);
            if (dot(p.centre(), look) < Math.cos(reach) && dot(p.centre(), mirror) < Math.cos(reach)) {
                continue;
            }
            if (p.ring()) {
                ring++;
            }
            int base = DEBRIS_BASE + debris * DEBRIS_TEXELS;
            texel(data, base, p.centre()[0], p.centre()[1], p.centre()[2], p.cosLimit());
            texel(data, base + 1, p.e1()[0], p.e1()[1], p.e1()[2], p.size());
            texel(data, base + 2, p.e2()[0], p.e2()[1], p.e2()[2], p.flat());
            texel(data, base + 3, p.cos(), p.sin(), p.n(), p.ring() ? 1.0 : 0.0);
            texel(data, base + 4, p.tx(), p.ty(), 0.0, 0.0);
            for (int j = 0; j < 7; j += 2) {
                texel(data, base + 5 + j / 2, j < p.n() ? p.ang()[j] : 0.0, j < p.n() ? p.rad()[j] : 0.0,
                        j + 1 < p.n() ? p.ang()[j + 1] : 0.0, j + 1 < p.n() ? p.rad()[j + 1] : 0.0);
            }
            debris++;
        }
        return new int[] {meteors, bolts, debris, ring};
    }

    /** The view's forward direction and the angle from it to a corner, from the paint's view and projection. */
    public static double[] view(org.joml.Matrix4fc view, org.joml.Matrix4fc projection) {
        double fx = -view.m02();
        double fy = -view.m12();
        double fz = -view.m22();
        double n = Math.sqrt(fx * fx + fy * fy + fz * fz);
        double tx = 1.0 / Math.abs(projection.m00());
        double ty = 1.0 / Math.abs(projection.m11());
        return new double[] {fx / n, fy / n, fz / n, Math.atan(Math.sqrt(tx * tx + ty * ty))};
    }
}
