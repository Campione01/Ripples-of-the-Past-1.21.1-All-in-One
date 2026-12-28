package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The reference-video aura (ADDENDUM-55 sections 1 and 9; gate 01v2 / 03v2 / 04v2 and the classic revision of 03:0x),
 * pure: the drifting flame tongues of one body, the dark shards flying out, the few white-gold glints, the classic
 * picture of the tongues as texels, the realm_cast envelope on the Stand and the purple bolts at the arms' opening.
 * Billboard coordinates: x right, y up, blocks from the body's centre (0.55 of its height above the feet). Every
 * function is refvideo_proto's of the same name, call for call on the same splitmix64 streams.
 */
@OnlyIn(Dist.CLIENT)
public final class RefAura {
    public static final int INK = 0x140C2C;
    public static final int DEEP = 0x2E1F6E;
    public static final int MID = 0x4E36B4;
    public static final int LITE = 0x8F78EA;
    public static final int GLINT_WHITE = 0xFFF6DA;
    public static final int GLINT_GOLD = 0xFFE9A8;
    public static final int GLINT_TIP = 0xF4C95D;
    public static final int BURST_CORE = 0xF4EEFF;
    public static final int BURST_GLOW = 0x9B5CFF;
    public static final int BURST_OUTER = 0x5A2FD0;

    public static final double PX = 1.0 / 16.0;
    public static final double GOLDEN = 0.6180339887498949;
    public static final double CENTRE = 0.55;
    public static final double BEHIND = 0.32;
    public static final double ARMAMENT_OUT = 0.2;
    public static final double MAX_ANGLE = Math.toRadians(155.0);
    public static final int TONGUES = 30;
    public static final double TONGUE_PERIOD = 12.0;
    public static final double TONGUE_GROW = 3.0;
    public static final double TONGUE_HOLD = 7.0;
    public static final double TONGUE_RISE = 0.35;
    public static final double SWAY_FREQ = 1.3;
    public static final double SWAY_SPEED = 0.45;
    public static final double CLASSIC_BAND = 0.3;
    public static final double CLASSIC_BAND_MIN = 0.3;
    public static final double MIST_OUT_X = 0.55;
    public static final double MIST_OUT_Y = 0.35;
    public static final double MIST_FLAME = 0.15;
    public static final int SHARDS = 8;
    public static final double SHARD_PERIOD = 12.0;
    public static final double SHARD_LIFE = 10.0;
    public static final int GLINTS = 3;
    public static final double GLINT_PERIOD = 14.0;
    public static final double GLINT_LIFE = 4.0;
    public static final double GLINT_DEPTH = 0.1;
    static final int[] GLINT_ARMS = {1, 1, 2, 1};
    static final int[][][] SHARD_SHAPES = {
            {{0, 0}, {1, 0}, {2, 0}, {3, 0}, {1, 1}, {2, 1}},
            {{0, 1}, {1, 0}, {1, 1}, {1, 2}, {2, 1}, {2, 2}, {3, 2}},
            {{0, 0}, {1, 0}, {2, 0}, {3, 0}, {0, 1}, {1, 1}, {2, 1}, {0, 2}, {1, 2}, {0, 3}}};
    /** The spine's sample points along a tongue (the prototype's 0, 1/6 .. 1). */
    public static final int SPINE = 7;

    public static final double CAST_IN = 3.0;
    public static final double CAST_OUT = 3.0;
    public static final double BURST_FROM = 20.0;
    public static final double BURST_TO = 23.0;
    public static final int BURST_BOLTS = 8;
    /** Palms (right, left) and the chest's front in model texels at cast ticks (model lane, a55-palms-realm.txt). */
    static final double[][] CAST_PALMS = {
            {0.0, -8.39, 14.28, 1.68, 8.35, 13.91, 2.92, -0.52, 20.40, 2.60},
            {15.0, -0.25, 20.55, 2.82, -0.16, 20.65, 1.95, 0.00, 22.45, 1.66},
            {20.0, -2.50, 27.30, 7.12, 3.87, 26.97, 7.93, 0.00, 23.74, 1.98},
            {22.0, -9.32, 30.33, 3.84, 12.09, 27.69, 4.11, 0.00, 22.21, 2.08},
            {26.0, -12.72, 19.43, 3.58, 12.96, 18.30, 0.73, 0.00, 20.99, 2.40}};

    private RefAura() {}

    // ---------------------------------------------------------------------------------------------- tongues

    /** One flame tongue of a body at one time: its slot, age, spine and life (refvideo_proto.Tongue). */
    public record Tongue(int k, double age, double t, double theta, double length, int w0, double swayA, double swayPh,
                         double rootX, double rootY, double dx, double dy, double nx, double ny, double g, double life) {
        public double sway(double s) {
            return swayA * s * Math.sin(2.0 * Math.PI * SWAY_FREQ * s - SWAY_SPEED * t + swayPh);
        }

        /** The spine's billboard point at s (0 root .. 1 tip). */
        public double[] at(double s) {
            double r = length * g * s;
            double sw = sway(s);
            return new double[] {rootX + dx * r + nx * sw, rootY + dy * r + TONGUE_RISE * r * s + ny * sw};
        }

        /** The spine's {@link #SPINE} points, x then y each. */
        public double[] spine() {
            double[] out = new double[SPINE * 2];
            for (int i = 0; i < SPINE; i++) {
                double[] p = at(i == SPINE - 1 ? 1.0 : i / 6.0);
                out[i * 2] = p[0];
                out[i * 2 + 1] = p[1];
            }
            return out;
        }
    }

    public static int tongueSlots(double h) {
        return (int) Math.rint(TONGUES * Math.min(1.4, Math.max(0.8, h / 1.8)));
    }

    private static double tonguePhase(int k) {
        return ((k * GOLDEN + 0.13) % 1.0) * TONGUE_PERIOD;
    }

    /** The how manieth tongue a slot has at t: each has numbers of its own. */
    public static long tongueCount(int k, double t) {
        return (long) Math.floor((t + tonguePhase(k)) / TONGUE_PERIOD);
    }

    /** The live tongues of one body at t (ticks with the partial tick), oldest first. */
    public static List<Tongue> tongues(long seed, double t, double h, double w, boolean armament) {
        int slots = tongueSlots(h);
        double hs = h / 1.8;
        double rx = 0.5 * w + 0.06 + (armament ? ARMAMENT_OUT : 0.0);
        double ry = 0.42 * h + (armament ? ARMAMENT_OUT : 0.0);
        List<Tongue> out = new ArrayList<>(slots);
        for (int k = 0; k < slots; k++) {
            double ph = tonguePhase(k);
            long c = tongueCount(k, t);
            double a = t + ph - c * TONGUE_PERIOD;
            CanonRandom r = RefSeeds.random(seed, 11, k, c);
            double[] u = new double[6];
            for (int i = 0; i < 6; i++) {
                u[i] = r.f();
            }
            double sgn = 2.0 * u[0] - 1.0;
            double theta = Math.copySign(Math.pow(Math.abs(sgn), 1.2), sgn) * MAX_ANGLE;
            double length = (0.45 + 0.65 * u[1]) * (0.8 + 0.35 * Math.max(Math.cos(theta), 0.0)) * hs;
            int w0 = 6 + (int) (u[2] * 4);
            double swayA = 0.05 + 0.07 * u[3];
            double swayPh = u[4] * 2.0 * Math.PI;
            double rho = 0.5 + 0.3 * u[5];
            double dx = Math.sin(theta);
            double dy = Math.cos(theta);
            double rootX = Math.sin(theta) * rx * rho + dx * 0.012 * a;
            double rootY = Math.cos(theta) * ry * rho + dy * 0.012 * a + 0.01 * a;
            double x = Math.min(1.0, a / TONGUE_GROW);
            double g = 1.0 - (1.0 - x) * (1.0 - x);
            double life = a < TONGUE_HOLD ? 1.0 : Math.max(0.0, 1.0 - (a - TONGUE_HOLD) / (TONGUE_PERIOD - TONGUE_HOLD));
            out.add(new Tongue(k, a, t, theta, length, w0, swayA, swayPh, rootX, rootY, dx, dy, Math.cos(theta),
                    -Math.sin(theta), g, life));
        }
        out.sort(Comparator.comparingDouble(tg -> -tg.age()));
        return out;
    }

    /** The billboard half-size the aura's picture can reach (refvideo_proto.aura_extent). */
    public static double extent(double h, double w, boolean armament) {
        double rx = 0.5 * w + MIST_OUT_X + (armament ? ARMAMENT_OUT : 0.0);
        double ry = 0.5 * h + MIST_OUT_Y + (armament ? ARMAMENT_OUT : 0.0);
        return Math.max(rx, ry) * (1 + MIST_FLAME * 1.35) + 1.4 * h / 1.8 + 0.3;
    }

    /** The closest point of a spine to (x, y): {param s 0..1, distance} (refvideo_proto._closest_vec). */
    public static double[] closest(double[] spine, double x, double y) {
        double bestS = 0.0;
        double bestD = 1e9;
        int n = SPINE - 1;
        for (int i = 0; i < n; i++) {
            double ax = spine[i * 2];
            double ay = spine[i * 2 + 1];
            double ux = spine[i * 2 + 2] - ax;
            double uy = spine[i * 2 + 3] - ay;
            double l2 = Math.max(ux * ux + uy * uy, 1e-12);
            double q = Math.max(0.0, Math.min(1.0, ((x - ax) * ux + (y - ay) * uy) / l2));
            double d = Math.hypot(ax + ux * q - x, ay + uy * q - y);
            if (d < bestD) {
                bestD = d;
                bestS = (i + q) / n;
            }
        }
        return new double[] {bestS, bestD};
    }

    /**
     * The classic picture of the tongues (rev 2): every tongue solid inside, a halftone band over its outer 30 % (of the
     * half width and of the length) falling from 1 to 0.3, nothing past its outline; a fading tongue narrows and
     * shortens. Texels {packed (i, j): colour}, the oldest tongue first so newer ones cover it.
     */
    public static Long2IntLinkedOpenHashMap classicGrid(long seed, double t, double h, double w, double density,
                                                        boolean armament) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        int n0 = (int) Math.ceil(extent(h, w, armament) / PX);
        double inner = 1.0 - CLASSIC_BAND;
        for (Tongue tg : tongues(seed, t, h, w, armament)) {
            if (tg.g() <= 0 || tg.life() <= 0) {
                continue;
            }
            double keep = Math.sqrt(Math.max(tg.life(), 0.0));
            if (keep <= 0) {
                continue;
            }
            double[] spine = tg.spine();
            double reach = 0.5 * tg.w0() * PX * keep + PX;
            double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y0 = Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
            for (int i = 0; i < SPINE; i++) {
                x0 = Math.min(x0, spine[i * 2]);
                x1 = Math.max(x1, spine[i * 2]);
                y0 = Math.min(y0, spine[i * 2 + 1]);
                y1 = Math.max(y1, spine[i * 2 + 1]);
            }
            int i0 = Math.max(-n0, (int) Math.floor((x0 - reach) / PX) - 1);
            int i1 = Math.min(n0, (int) Math.ceil((x1 + reach) / PX) + 1);
            int j0 = Math.max(-n0, (int) Math.floor((y0 - reach) / PX) - 1);
            int j1 = Math.min(n0, (int) Math.ceil((y1 + reach) / PX) + 1);
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    double[] sd = closest(spine, (i + 0.5) * PX, (j + 0.5) * PX);
                    double s = sd[0];
                    double hw = Math.max(0.5 * tg.w0() * PX * (1.0 - 0.6 * s) * keep, 1e-4);
                    double a = Math.max(sd[1] / hw, s / Math.max(keep, 1e-4));
                    double c = a < inner ? 1.0 : a < 1.0 ? 1.0 - (1.0 - CLASSIC_BAND_MIN) * (a - inner) / CLASSIC_BAND : 0.0;
                    if (RefSeeds.bayer(i, j) < c * density) {
                        out.put(MarkCracks.pack(i, j), a < 0.35 && s < 0.2 ? LITE : a < inner ? MID : DEEP);
                    }
                }
            }
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------- shards, glints

    /** A dark shard flying out: slot, age, billboard position, depth toward the camera's far side, shape, quarter turns. */
    public record Shard(int k, double age, double x, double y, double depth, int shape, int rot, boolean hi) {
        public double fade() {
            return Math.max(0.0, Math.min(1.0, (SHARD_LIFE - age) / 3.0));
        }
    }

    public static List<Shard> shards(long seed, double t, double h, double w, boolean armament) {
        double rx = 0.5 * w + 0.1 + (armament ? ARMAMENT_OUT : 0.0);
        double ry = 0.42 * h + (armament ? ARMAMENT_OUT : 0.0);
        List<Shard> out = new ArrayList<>();
        for (int k = 0; k < SHARDS; k++) {
            double ph = ((k * GOLDEN + 0.37) % 1.0) * SHARD_PERIOD;
            long c = (long) Math.floor((t + ph) / SHARD_PERIOD);
            double a = t + ph - c * SHARD_PERIOD;
            if (a >= SHARD_LIFE) {
                continue;
            }
            CanonRandom r = RefSeeds.random(seed, 2, k, c);
            double u1 = r.f(), u2 = r.f(), u3 = r.f(), u4 = r.f(), u5 = r.f(), u6 = r.f();
            double theta = (2.0 * u1 - 1.0) * Math.toRadians(160.0);
            double speed = 0.09 + 0.06 * u2;
            double dx = Math.sin(theta);
            double dy = Math.cos(theta);
            out.add(new Shard(k, a, dx * rx * 0.9 + dx * speed * a, dy * ry * 0.9 + dy * speed * a + 0.004 * a * a,
                    (u3 - 0.5) * 0.7, (int) (u4 * 3) % 3, (int) (u5 * 4 + a * (u6 < 0.5 ? 0.25 : -0.25)) & 3, u6 < 0.6));
        }
        return out;
    }

    /** A shard's cells (right, up) from its place, turned as it is; the first is the one that may be lighter. */
    public static int[][] shardCells(Shard sh) {
        int[][] shape = SHARD_SHAPES[sh.shape()];
        int[][] out = new int[shape.length][];
        for (int idx = 0; idx < shape.length; idx++) {
            int a = shape[idx][0];
            int b = shape[idx][1];
            for (int q = 0; q < sh.rot(); q++) {
                int na = -b;
                b = a;
                a = na;
            }
            out[idx] = new int[] {a, b};
        }
        return out;
    }

    public static Long2IntLinkedOpenHashMap shardTexels(Shard sh, double density) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        int[][] cells = shardCells(sh);
        for (int idx = 0; idx < cells.length; idx++) {
            int a = cells[idx][0];
            int b = cells[idx][1];
            if (RefSeeds.kept(a, b, density * sh.fade())) {
                out.put(MarkCracks.pack(a, b), idx == 0 && sh.hi() ? LITE : INK);
            }
        }
        return out;
    }

    /** A white-gold glint just outside the body's outline: slot, age, billboard position, arm in texels. */
    public record Glint(int k, double age, double x, double y, int arm) {}

    public static List<Glint> glints(long seed, double t, double h, double w) {
        List<Glint> out = new ArrayList<>();
        for (int k = 0; k < GLINTS; k++) {
            double ph = ((k * GOLDEN + 0.71) % 1.0) * GLINT_PERIOD;
            long c = (long) Math.floor((t + ph) / GLINT_PERIOD);
            double a = t + ph - c * GLINT_PERIOD;
            if (a >= GLINT_LIFE) {
                continue;
            }
            CanonRandom r = RefSeeds.random(seed, 3, k, c);
            double theta = (2.0 * r.f() - 1.0) * Math.toRadians(150.0);
            double rad = 1.0 + 0.3 * r.f();
            out.add(new Glint(k, a, Math.sin(theta) * (0.5 * w + 0.22) * rad, Math.cos(theta) * (0.5 * h + 0.1) * rad,
                    GLINT_ARMS[Math.min(3, (int) a)]));
        }
        return out;
    }

    public static Long2IntLinkedOpenHashMap glintTexels(Glint g) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        out.put(MarkCracks.pack(0, 0), GLINT_WHITE);
        for (int m = 1; m <= g.arm(); m++) {
            int col = m == 1 ? GLINT_WHITE : m == g.arm() ? GLINT_TIP : GLINT_GOLD;
            out.put(MarkCracks.pack(m, 0), col);
            out.put(MarkCracks.pack(-m, 0), col);
            out.put(MarkCracks.pack(0, m), col);
            out.put(MarkCracks.pack(0, -m), col);
        }
        return out;
    }

    /** The core's aura opacity setting (0..2, default 0.9) as our density and intensity: 1 at the default. */
    public static double globalAlphaFactor(double globalAlpha) {
        return Math.min(globalAlpha, 1.0) / 0.9;
    }

    // ---------------------------------------------------------------------------------------------- realm_cast

    /**
     * Our aura's strength on the Stand at cast tick t of a lead-in of {@code end} ticks: in over CAST_IN, full to the
     * pull, then out over CAST_OUT (a transfer that is late); outside the cast 0. A cancel is the realm's castFade.
     */
    public static double castEnvelope(double t, double end) {
        if (t < 0) {
            return 0.0;
        }
        if (t <= end) {
            return Math.min(1.0, t / CAST_IN);
        }
        return Math.max(0.0, Math.min(1.0, end / CAST_IN) * (1.0 - (t - end) / CAST_OUT));
    }

    /** (right palm, left palm, chest) in model texels at cast tick t, linear between the table's rows. */
    public static double[][] castPoints(double t) {
        double[][] rows = CAST_PALMS;
        if (t <= rows[0][0]) {
            return points(rows[0], rows[0], 0.0);
        }
        for (int i = 0; i + 1 < rows.length; i++) {
            if (t <= rows[i + 1][0]) {
                return points(rows[i], rows[i + 1], (t - rows[i][0]) / (rows[i + 1][0] - rows[i][0]));
            }
        }
        return points(rows[rows.length - 1], rows[rows.length - 1], 0.0);
    }

    private static double[][] points(double[] a, double[] b, double k) {
        double[][] out = new double[3][3];
        for (int p = 0; p < 3; p++) {
            for (int c = 0; c < 3; c++) {
                double pa = a[1 + p * 3 + c];
                double pb = b[1 + p * 3 + c];
                out[p][c] = pa + (pb - pa) * k;
            }
        }
        return out;
    }

    /** Model texels (x the body's left, y up from the feet, z forward) to the world for a body at feet turned yaw. */
    public static Vec3 modelToWorld(Vec3 feet, double yawDeg, double[] p) {
        double c = Math.cos(Math.toRadians(yawDeg));
        double s = Math.sin(Math.toRadians(yawDeg));
        return new Vec3(feet.x + (c * p[0] - s * p[2]) * PX, feet.y + p[1] * PX, feet.z + (s * p[0] + c * p[2]) * PX);
    }

    /**
     * The tick's bolts of the burst at the arms' opening (ticks 20-22): polylines (world) from the palms and the chest,
     * up and out, jagged, each followed by its fork; re-drawn every tick (refvideo_proto.burst_bolts).
     */
    public static List<List<Vec3>> burstBolts(long seed, double tick, List<Vec3> origins) {
        List<List<Vec3>> out = new ArrayList<>();
        if (tick < BURST_FROM || tick >= BURST_TO) {
            return out;
        }
        long nTick = (long) Math.floor(tick);
        for (int m = 0; m < BURST_BOLTS; m++) {
            CanonRandom r = RefSeeds.random(seed, 7, nTick, m);
            double[] o = vec(origins.get(m % origins.size()));
            double ang = (2.0 * r.f() - 1.0) * Math.toRadians(75.0);
            double yaw = r.f() * 2.0 * Math.PI;
            double len = 1.2 + 1.4 * r.f();
            double[] d = {Math.sin(ang) * Math.cos(yaw), Math.cos(ang), Math.sin(ang) * Math.sin(yaw)};
            List<double[]> pts = new ArrayList<>();
            pts.add(o);
            pts.add(add(o, scale(d, len)));
            for (int level = 0; level < 4; level++) {
                List<double[]> next = new ArrayList<>();
                next.add(pts.get(0));
                for (int i = 0; i + 1 < pts.size(); i++) {
                    double[] a = pts.get(i);
                    double[] b = pts.get(i + 1);
                    double[] seg = sub(b, a);
                    double[] side = cross(seg, new double[] {0.3, 0.1, 0.9});
                    side = scale(side, 1.0 / Math.max(norm(side), 1e-9));
                    double[] up = cross(seg, side);
                    up = scale(up, 1.0 / Math.max(norm(up), 1e-9));
                    double amp = norm(seg) * 0.28;
                    double fs = r.f() - 0.5;
                    double fu = r.f() - 0.5;
                    double[] mid = add(add(scale(add(a, b), 0.5), scale(side, fs * amp)), scale(up, fu * amp));
                    next.add(mid);
                    next.add(b);
                }
                pts = next;
            }
            out.add(world(pts));
            int fi = 4 + (int) (r.f() * 6);
            double fx = r.f() - 0.5;
            double fz = r.f() - 0.5;
            double[] fd = add(d, new double[] {fx, 0.2, fz});
            fd = scale(fd, 1.0 / norm(fd));
            List<double[]> fork = new ArrayList<>();
            fork.add(pts.get(fi));
            for (int q = 0; q < 4; q++) {
                double step = 0.12 + 0.1 * r.f();
                double jx = r.f() - 0.5;
                double jy = r.f() - 0.5;
                double jz = r.f() - 0.5;
                fork.add(add(add(fork.get(fork.size() - 1), scale(fd, step)), new double[] {jx * 0.08, jy * 0.08, jz * 0.08}));
            }
            out.add(world(fork));
        }
        return out;
    }

    private static List<Vec3> world(List<double[]> pts) {
        List<Vec3> out = new ArrayList<>(pts.size());
        for (double[] p : pts) {
            out.add(new Vec3(p[0], p[1], p[2]));
        }
        return out;
    }

    private static double[] vec(Vec3 v) {
        return new double[] {v.x, v.y, v.z};
    }

    private static double[] add(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] scale(double[] a, double k) {
        return new double[] {a[0] * k, a[1] * k, a[2] * k};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double norm(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }
}
