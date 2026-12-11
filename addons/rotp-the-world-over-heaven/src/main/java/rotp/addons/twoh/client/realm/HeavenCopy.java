package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.realm.RealmRealityCopy;

/**
 * The reality copy's picture (REALM-FX.md 11.4, phase B3), pure: what the client draws at a moment, as lists of draws,
 * the same as the prototype's (realm55_copy_b.py) call for call. Ticks throughout. The server places the blocks
 * (RealmRealityCopy) and the copy's shape is its own {@link RealmRealityCopy.Shape}; the client adds only light and
 * loose pieces: fragments of the rim (block models of the rim column's blocks) rising after arrival, then floating;
 * squares crumbling off the rim; and, while the copy builds, a ring at the build front, the blocks just under it lit,
 * a faint curtain on the radius and motes rising off the front layer. The front's height is the frame's layer (the
 * last layer the server processed), never processed / total (which also counts the light blocks). {@code arena} is
 * the arena centre block's corner (cx, cy, cz): the copy's middle is (cx + 0.5, cz + 0.5), its ground's top y = cy.
 */
public final class HeavenCopy {
    public static final float TPS = 20.0F;
    static final double PX = 1.0 / 16.0;
    public static final int LIGHT_PURPLE = 0xC9A7F0;
    public static final int RIM_WHITE = 0xF6EEFF;
    public static final int PURPLE = 0x8135B8;
    /** The front's pieces fade out this long after COMPLETE. */
    public static final int FADE_TICKS = 10;
    static final double RISE_TICKS = 30.0;
    static final double DELAY_TICKS = 20.0;
    /** The rim's crumbling squares and the front's rising ones at radius 32 (the approved pictures); their density holds. */
    static final int RIM_MOTES = 70;
    static final int RISE_MOTES = 120;
    /** The rising ones at most (radius 144 at the same density): a realm of 256 thins them, the frame stays cheap. */
    static final int RISE_MOTES_MAX = 2400;
    /** One fragment per ~5 blocks of rim up to radius 262 (ADDENDUM-60 copies up to 256). */
    static final int FRAGMENTS_MAX = 330;
    static final int FRAG_SEED = 411;
    static final int MOTE_SEED = 421;
    static final int RISE_SEED = 431;

    public enum Kind { FRAGMENT, RIM_MOTE, DUST, RING, BAND, CURTAIN, RISE_MOTE, SPARK }

    /** One fragment of the rim: where it breaks off, how it floats, which layer under the ground's top it is from. */
    public record Fragment(double phi, double r0, double out, double height, double size, int layer, double[] rot,
                           double[] spin, double bob, double delay) {}

    /**
     * One draw. {@code at} a point (or, for RING / BAND / CURTAIN, null); {@code y}, {@code y0} heights; {@code rim}
     * the rim column (x, z) whose block a fragment or mote shows; {@code rgb} 0xRRGGBB (or -1 for a block's own).
     */
    public record Prim(Kind kind, int index, Vec3 at, double size, double[] rot, int layer, int[] rim, int rgb,
                       double alpha, double y, double y0, double radius, int points) {
        static Prim of(Kind kind, int index, Vec3 at, double size, double[] rot, int layer, int[] rim, int rgb, double alpha) {
            return new Prim(kind, index, at, size, rot, layer, rim, rgb, alpha, 0, 0, 0, 0);
        }
    }

    private HeavenCopy() {}

    static double hash(int seed, int i, int j) {
        return HeavenSky55.hash2(i, j, seed);
    }

    // ---- the shape and its rim ----

    public static RealmRealityCopy.Shape shape(int radius, int depth, int height, long edgeSeed) {
        return new RealmRealityCopy.Shape(radius, depth, height, edgeSeed);
    }

    static boolean column(RealmRealityCopy.Shape shape, int x, int z) {
        return shape.contains(BlockPos.ZERO, new BlockPos(x, 0, z));
    }

    /** The copied columns relative to the centre block, z-major with x rising (the band's walk). */
    public static HeavenCopyBand.Columns columns(RealmRealityCopy.Shape shape) {
        int r = shape.radius();
        int side = 2 * r + 1;
        int[] xs = new int[side * side];
        int[] zs = new int[side * side];
        int n = 0;
        for (int z = -r; z <= r; z++) {
            for (int x = -r; x <= r; x++) {
                if (column(shape, x, z)) {
                    xs[n] = x;
                    zs[n++] = z;
                }
            }
        }
        return new HeavenCopyBand.Columns(r, java.util.Arrays.copyOf(xs, n), java.util.Arrays.copyOf(zs, n));
    }

    /**
     * How far out the copy reaches along phi from the centre block's middle: the ray at r is in column
     * floor(0.5 + r cos phi) (block indices from the centre block, as the server counts); stepping in a quarter block
     * from R + 0.75.
     */
    static double rimRadius(double phi, RealmRealityCopy.Shape shape) {
        double c = Math.cos(phi), s = Math.sin(phi);
        for (double r = shape.radius() + 0.75; r > 0; r -= 0.25) {
            if (column(shape, (int) Math.floor(0.5 + r * c), (int) Math.floor(0.5 + r * s))) {
                return r;
            }
        }
        return 0.0;
    }

    /** One fragment per ~5 blocks of rim (at least 16), three in ten big (1.0-1.7), else 0.3-0.85. */
    public static List<Fragment> fragments(RealmRealityCopy.Shape shape) {
        int radius = shape.radius();
        int n = Math.max(16, Math.min(FRAGMENTS_MAX, (int) (2 * Math.PI * radius / 5)));
        int s = FRAG_SEED + (int) (shape.edgeSeed() & 0xFFFF);
        List<Fragment> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            double phi = 2 * Math.PI * (i + 0.7 * (hash(s, i, 0) - 0.5)) / n;
            boolean big = hash(s, i, 1) < 0.3;
            double size = big ? 1.0 + 0.7 * hash(s, i, 2) : 0.3 + 0.55 * hash(s, i, 2);
            double u = hash(s, i, 3);
            int layer = u < 0.45 ? 0 : u < 0.8 ? 1 : 2 + (int) (hash(s, i, 4) * 2);
            out.add(new Fragment(phi, rimRadius(phi, shape) - 0.5, 0.8 + 4.2 * hash(s, i, 5) + (big ? 1.0 : 0.0),
                    (0.4 + 6.6 * hash(s, i, 6)) * (layer == 0 ? 1.0 : 0.7), size, layer,
                    new double[] {6.283 * hash(s, i, 7), 6.283 * hash(s, i, 8), 6.283 * hash(s, i, 9)},
                    new double[] {0.5 * (hash(s, i, 10) - 0.5), 0.5 * (hash(s, i, 11) - 0.5), 0.5 * (hash(s, i, 12) - 0.5)},
                    6.283 * hash(s, i, 13), hash(s, i, 14)));
        }
        return out;
    }

    /** The rim column a fragment came from (world block coordinates): the last copied column on its ray. */
    static int[] rimColumn(Fragment f, Vec3 arena) {
        double r = Math.max(f.r0() + 0.5, 0.0);
        return new int[] {(int) arena.x + (int) Math.floor(0.5 + r * Math.cos(f.phi())),
                (int) arena.z + (int) Math.floor(0.5 + r * Math.sin(f.phi()))};
    }

    // ---- poses ----

    /** A fragment's place, tumble and how far it has risen (0..1), ticks after arrival. */
    public record Pose(Vec3 at, double[] rot, double ease) {}

    static Pose pose(Fragment f, Vec3 arena, double ticks) {
        double t = ticks / TPS;
        double k = Math.min(Math.max((ticks - f.delay() * DELAY_TICKS) / RISE_TICKS, 0.0), 1.0);
        double ease = 1 - Math.pow(1 - k, 3);
        double phi = f.phi() + 0.004 * Math.max(t, 0.0) * ease;
        double r = f.r0() + f.out() * ease;
        double rest = arena.y - 0.5 - f.layer();
        double y = rest + (arena.y + f.height() - rest) * ease + 0.15 * Math.sin(1.2 * t + f.bob()) * ease;
        double[] rot = new double[3];
        for (int i = 0; i < 3; i++) rot[i] = f.rot()[i] + f.spin()[i] * t * ease;
        return new Pose(new Vec3(arena.x + 0.5 + r * Math.cos(phi), y, arena.z + 0.5 + r * Math.sin(phi)), rot, ease);
    }

    // ---- levels ----

    /** The front's pieces: 1 while building, fading over 10 ticks after COMPLETE (negative: not complete). */
    public static double frontAlpha(double sinceComplete) {
        return sinceComplete < 0 ? 1.0 : Math.max(0.0, 1.0 - sinceComplete / FADE_TICKS);
    }

    /**
     * How much a block face just under the front glows, by how far under it is: {level, grid}. Classic three hard
     * steps (0.42 / 0.24 / 0.11 within 0.5 / 1 / 1.6 blocks) and its texel grid's edges at 0.4 within one block;
     * realistic 0.75 e^(-below / 0.45); nothing above the front or 1.6 under it.
     */
    public static double[] band(double below, boolean real) {
        if (below < -0.02 || below >= 1.6) {
            return new double[] {0.0, 0.0};
        }
        if (real) {
            return new double[] {0.75 * Math.exp(-Math.max(below, 0.0) / 0.45), 0.0};
        }
        return new double[] {below < 0.5 ? 0.42 : below < 1.0 ? 0.24 : 0.11, below < 1.0 ? 0.4 : 0.0};
    }

    /** The curtain per crossing, a fraction of the way from the ground to the front: classic four steps, realistic smooth. */
    public static double curtain(double fraction, boolean real) {
        double h = Math.min(Math.max(fraction, 0.0), 0.999);
        return real ? 0.02 + 0.12 * h * h : Math.floor(h * 4) / 4 * 0.10 + 0.02;
    }

    /** One tick of the shown front toward the newest layer: at most one layer a tick, never past it. */
    public static double easedFront(double shown, double target) {
        return target <= shown ? target : Math.min(target, shown + 1.0);
    }

    // ---- the cast's tell (origin world, classic) ----

    /**
     * The block grid's shimmer behind the cast's sweep, by how far behind it a block is and its distance from the
     * centre: three steps over the 6 blocks behind (0.36 within 2, 0.2 within 4, 0.1 within 6), only inside the copy.
     */
    public static double tellShimmer(double behind, double distance, int radius) {
        if (distance >= radius || behind <= 0 || behind >= 6.0) {
            return 0.0;
        }
        return behind < 2 ? 0.36 : behind < 4 ? 0.2 : 0.1;
    }

    /**
     * When the sweep (out to the pull radius in SWEEP_TICKS) passes the copy radius; a copy reaching past the pull
     * radius (the copy is min(R, cap), the pull R - 3: ADDENDUM-60) is taken as passed when the sweep ends there.
     */
    public static double tellPassed(int radius, double pullRadius) {
        return HeavenRealmTimeline.SWEEP_TICKS * Math.min(radius, pullRadius) / Math.max(pullRadius, 1.0);
    }

    /** How far the copy volume's curtain has risen (0..1): over 0.35 s (7 ticks) from when the sweep passes the radius. */
    public static double tellRise(double castTicks, int radius, double pullRadius) {
        return Math.min(Math.max((castTicks - tellPassed(radius, pullRadius)) / 7.0, 0.0), 1.0);
    }

    /** The rim's crumbling squares for a copy of this radius: 70 at 32, the same per block of rim (at least 8). */
    static int rimMotes(int radius) {
        return Math.max(8, (int) Math.round(RIM_MOTES * radius / 32.0));
    }

    /** The front's rising squares: 120 at 32, the same per block of area (at least 4, at most RISE_MOTES_MAX). */
    static int riseMotes(int radius) {
        double k = radius / 32.0;
        return Math.max(4, (int) Math.min(RISE_MOTES_MAX, Math.round(RISE_MOTES * k * k)));
    }

    /** The tell's curtain per crossing, a fraction of the copy height up: four steps fading upward, 0.14 at the bottom. */
    public static double tellCurtain(double fraction) {
        double h = Math.min(Math.max(fraction, 0.0), 0.999);
        return (4 - Math.floor(h * 4)) / 4 * 0.14;
    }

    static int ringPoints(int radius) {
        return Math.max(64, (int) Math.round(2 * Math.PI * radius * 4.5));
    }

    // ---- one moment ----

    /**
     * Everything the copy draws at {@code ticks} after arrival: the fragments, the rim's motes (and, realistic, dust);
     * while the front shows ({@link #frontAlpha}), the ring, the band, the curtain and the rising motes (sparks).
     */
    public static List<Prim> frame(RealmRealityCopy.Shape shape, List<Fragment> table, Vec3 arena, double frontLayer,
                                   double ticks, double sinceComplete, boolean real) {
        List<Prim> out = new ArrayList<>();
        for (int i = 0; i < table.size(); i++) {
            Fragment f = table.get(i);
            Pose p = pose(f, arena, ticks);
            if (p.ease() <= 0) continue;
            out.add(Prim.of(Kind.FRAGMENT, i, p.at(), f.size(), p.rot(), f.layer(), rimColumn(f, arena), -1, 1.0));
        }
        rimMotes(table, arena, rimMotes(shape.radius()), ticks, real, out);
        double a = frontAlpha(sinceComplete);
        if (a > 0) {
            double frontY = arena.y + frontLayer + 1.0;
            out.add(new Prim(Kind.RING, 0, null, 0, null, 0, null, mix(RIM_WHITE, 0.5, LIGHT_PURPLE, 0.5), a, frontY, 0,
                    shape.radius(), ringPoints(shape.radius())));
            out.add(new Prim(Kind.BAND, 0, null, 0, null, 0, null, -1, a, frontY, 0, shape.radius(), 0));
            out.add(new Prim(Kind.CURTAIN, 0, null, 0, null, 0, null, mix(LIGHT_PURPLE, 0.8, RIM_WHITE, 0.2), a, frontY, arena.y,
                    shape.radius(), 0));
            riseMotes(arena, shape.radius(), frontY, ticks, real, a, out);
        }
        return out;
    }

    static void rimMotes(List<Fragment> table, Vec3 arena, int count, double ticks, boolean real, List<Prim> out) {
        double t = ticks / TPS;
        int n = table.size();
        for (int i = 0; i < count; i++) {
            Fragment f = table.get(((int) (hash(MOTE_SEED, i, 0) * n)) % n);
            double phi = f.phi() + 0.16 * (hash(MOTE_SEED, i, 1) - 0.5);
            double life = 1.6 + 1.0 * hash(MOTE_SEED, i, 2);
            double age = frac(t / life + hash(MOTE_SEED, i, 3));
            double r = f.r0() + 0.2 + age * (0.8 + 1.7 * hash(MOTE_SEED, i, 4));
            double y = arena.y - (0.2 + 3.3 * hash(MOTE_SEED, i, 5)) + age * life * (0.5 + 0.7 * hash(MOTE_SEED, i, 6));
            int layer = y > arena.y - 0.6 ? 0 : y > arena.y - 2.5 ? 1 : 2;
            double a = Math.sin(age * Math.PI);
            double size = (1.5 + 1.5 * hash(MOTE_SEED, i, 7)) * PX;
            Vec3 at = new Vec3(arena.x + 0.5 + r * Math.cos(phi), y, arena.z + 0.5 + r * Math.sin(phi));
            out.add(Prim.of(Kind.RIM_MOTE, i, at, size, null, layer, rimColumn(f, arena), -1, 0.95 * a));
            if (real && i % 2 == 0) {
                out.add(Prim.of(Kind.DUST, i, at, 2.5 * size, null, 0, null, mix(LIGHT_PURPLE, 0.8, RIM_WHITE, 0.2), 0.35 * a));
            }
        }
    }

    static void riseMotes(Vec3 arena, int radius, double frontY, double ticks, boolean real, double fade, List<Prim> out) {
        double t = ticks / TPS;
        int[] colours = {RIM_WHITE, LIGHT_PURPLE, mix(PURPLE, 0.5, LIGHT_PURPLE, 0.5)};
        int count = riseMotes(radius);
        for (int i = 0; i < count; i++) {
            double a = 2 * Math.PI * hash(RISE_SEED, i, 0);
            double r = radius * Math.sqrt(hash(RISE_SEED, i, 1));
            double life = 0.5 + 0.5 * hash(RISE_SEED, i, 2);
            double age = frac(t / life + hash(RISE_SEED, i, 3));
            Vec3 at = new Vec3(arena.x + 0.5 + r * Math.cos(a), frontY - 0.4 + age * 1.4, arena.z + 0.5 + r * Math.sin(a));
            int c = colours[((int) (hash(RISE_SEED, i, 4) * 3)) % 3];
            out.add(Prim.of(real ? Kind.SPARK : Kind.RISE_MOTE, i, at, 2 * PX, null, 0, null, c,
                    0.9 * Math.sin(age * Math.PI) * fade));
        }
    }

    /** Python's x % 1.0 for any sign. */
    static double frac(double x) {
        return x - Math.floor(x);
    }

    /** a * wa + b * wb per channel, rounded to 0..255 (the prototype mixes in floats; the draws take bytes). */
    static int mix(int a, double wa, int b, double wb) {
        int out = 0;
        for (int sh = 16; sh >= 0; sh -= 8) {
            double v = ((a >> sh) & 255) * wa + ((b >> sh) & 255) * wb;
            out |= Math.min(255, Math.max(0, (int) Math.round(v))) << sh;
        }
        return out;
    }
}
