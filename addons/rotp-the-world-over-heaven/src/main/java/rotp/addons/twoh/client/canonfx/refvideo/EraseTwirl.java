package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The erase's reality twirl and the light warp of the other overwrites, pure. The picture turns only in an ellipse round
 * the target, on the plane through its centre (0.55 of its height) turned to the camera, half axes its half box plus 0.5
 * block (the light warp: 0.25). A point at normalised radius r turns by max x strength x (1 - r)^power, exactly 0 at the
 * edge, and samples a little further out near the centre (the local pinch), so nothing outside moves (the owner's 06v3).
 * <p>
 * The erase's timeline follows the friend's recordings (2026-12-13 16-50-59 frames 308 to 318, 30 fps): the twist is at
 * full strength from its first tick, the body shrinks to the centre over ticks 4 to 7 and is gone at tick 7, the ground
 * unwinds over two more ticks, then, from tick 9 when the twist is gone, faint violet motes linger where it stood until
 * tick 27 (the commercial reference's last frames). Earlier, the twirl pass (drawn after them) would turn the motes with
 * the ground. Bodies erased within 3 ticks and 3 blocks of each other share one twirl.
 */
public final class EraseTwirl {
    public static final int ERASE_TICKS = 27;
    public static final double CENTRE = 0.55;
    public static final double WARP_IN = 1.0;
    public static final double VANISH = 7.0;
    public static final double WARP_CLOSE = 9.0;
    public static final double COLLAPSE_FROM = 4.0;
    public static final double COLLAPSE_TO = VANISH;
    public static final double GLOW_FROM = WARP_CLOSE;
    public static final double GLOW_TO = ERASE_TICKS;
    public static final double GLOW_RISE = 0.02;
    public static final int AFTERGLOW = 0xB9A2FF;
    public static final int AFTERGLOW_CORE = 0xE6DCFF;
    public static final double GLOW_FRONT = 0.2;

    public static final int MERGE_TICKS = 3;
    public static final double MERGE_BLOCKS = 3.0;
    /** A joined group's region grows to its new size over this many ticks. */
    public static final double GROW_TICKS = 2.0;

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

    /** The light warp's fallback swirl: small pale motes turning inward. */
    public static final int SWIRL_MOTES = 8;
    public static final double SWIRL_TURN = Math.PI / 2;
    public static final double SWIRL_FROM = 0.9;
    public static final double SWIRL_TO = 0.3;
    public static final double SWIRL_ALPHA = 0.75;
    public static final int SWIRL_COLOUR = 0xEDE6FF;

    private EraseTwirl() {}

    static double smooth01(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return x * x * (3 - 2 * x);
    }

    /** 0..1: the twist's strength at tick t of an erase: up in one tick, full until the body is gone, out in two. */
    public static double warpStrength(double t) {
        if (t <= 0) {
            return 0.0;
        }
        if (t < WARP_IN) {
            return smooth01(t / WARP_IN);
        }
        if (t <= VANISH) {
            return 1.0;
        }
        if (t < WARP_CLOSE) {
            return 1.0 - smooth01((t - VANISH) / (WARP_CLOSE - VANISH));
        }
        return 0.0;
    }

    /** The body's size about the region's centre: 1 until tick 4, 0 at tick 7 (then it is not drawn). */
    public static double collapseScale(double t) {
        return 1.0 - smooth01((t - COLLAPSE_FROM) / (COLLAPSE_TO - COLLAPSE_FROM));
    }

    /**
     * The half axes of the twist a body's copy gives itself at tick t of its erase, or null for none.
     * <ul>
     * <li>While the copy shrinks (ticks 4 to 7) it turns as the whole body did, in miniature: the region's half axes,
     * shrunk with it. The screen pass cannot turn a shrunk copy, because its twist would sample the sky or far ground
     * beyond the copy, outside the target's envelope, which reftwirl.fsh does not take (RA-43 b, rc-a-318).</li>
     * <li>When the screen pass missed the frame, the copy takes the region's own twist instead.</li>
     * </ul>
     */
    public static double[] copyTwist(double rx, double ry, double t, boolean passMissed) {
        if (passMissed) {
            return new double[] {rx, ry};
        }
        double s = collapseScale(t);
        return s > 0.0 && s < 1.0 ? new double[] {rx * s, ry * s} : null;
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

    /**
     * Where the plane point (x, y) is carried by the erase's twist: the inverse of {@link #source}, so the point lands
     * where the screen pass would have drawn it. The body's own twist when the screen pass could not draw the frame.
     */
    public static double[] twist(double x, double y, double rx, double ry, double strength) {
        double u = x / rx;
        double v = y / ry;
        double r = Math.hypot(u, v);
        if (r >= 1.0 || r == 0.0 || strength <= 0.0) {
            return new double[] {x, y};
        }
        // source() samples radius p * k(p) for the drawn radius p; that grows with p, so bisect for the p it sends here.
        double lo = 0.0;
        double hi = r;
        for (int i = 0; i < 40; i++) {
            double mid = 0.5 * (lo + hi);
            double m = 1.0 - mid;
            if (mid * (1.0 + strength * PINCH * m * m * m) < r) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        double p = 0.5 * (lo + hi);
        double q = 1.0 - p;
        double phi = strength * MAX * Math.pow(q, POWER);
        double scale = p / r;
        double c = Math.cos(phi);
        double s = Math.sin(phi);
        return new double[] {(c * u - s * v) * scale * rx, (s * u + c * v) * scale * ry};
    }

    /** A point of a body scaled toward the centre by k (camera-relative or world). */
    public static void toward(float[] xyz, int at, float cx, float cy, float cz, float k) {
        xyz[at] = cx + (xyz[at] - cx) * k;
        xyz[at + 1] = cy + (xyz[at + 1] - cy) * k;
        xyz[at + 2] = cz + (xyz[at + 2] - cz) * k;
    }

    // ---------------------------------------------------------------------------------------------- the light fallback

    /**
     * The screen pass missed a twirl: at least one whole frame was rendered since the twirl began and the pass did not
     * draw it in the frame before this one (frames counted by the pass, so the frame rate does not matter). A light warp
     * then falls back to its swirl, an erase's bodies twist themselves.
     */
    public static boolean passMissed(long addedFrame, long coveredFrame, long frame) {
        return frame >= addedFrame + 2 && coveredFrame < frame - 1;
    }

    /**
     * The fallback swirl at tick t of a light warp of half axes rx, ry: at most {@link #SWIRL_MOTES} motes {x, y, alpha}
     * on the camera plane round the region's centre, turning a quarter inward from near the rim to 0.3 of the radius over
     * the warp's 8 ticks, their alpha following its strength up to {@link #SWIRL_ALPHA}. The same seed gives every client
     * the same swirl.
     */
    public static double[][] lightSwirl(long seed, double t, double rx, double ry) {
        double alpha = SWIRL_ALPHA * lightStrength(t) / LIGHT_STRENGTH;
        if (alpha <= 0.0) {
            return new double[0][];
        }
        double k = t / LIGHT_TICKS;
        double[][] motes = new double[SWIRL_MOTES][];
        for (int m = 0; m < SWIRL_MOTES; m++) {
            CanonRandom r = RefSeeds.random(seed, 11, m);
            double a = (m + 0.6 * r.f()) * 2 * Math.PI / SWIRL_MOTES + SWIRL_TURN * k;
            double d = (SWIRL_FROM - 0.1 * r.f()) * (1.0 - k) + SWIRL_TO * k;
            motes[m] = new double[] {Math.cos(a) * d * rx, Math.sin(a) * d * ry, alpha};
        }
        return motes;
    }

    // ---------------------------------------------------------------------------------------------- decoration

    /** The lingering glow at tick t (ticks 9 to 27): its strength and six motes {dx, dy, dz, size} from the feet. */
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

    /** One classic draw: texels on a plane turned to the camera at a point (opaque). */
    public record Draw(Vec3 at, Long2IntLinkedOpenHashMap texels) {}

    /** The motes' classic picture at tick t of an erase, round the feet where the bodies stood. */
    public static List<Draw> draws(Vec3 feet, long seed, double t) {
        List<Draw> out = new ArrayList<>();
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

    /** One swirl mote as 2 x 2 texels centred on its point, thinned by the ordered dither as it fades. */
    public static Long2IntLinkedOpenHashMap swirlTexels(int salt, double alpha) {
        Long2IntLinkedOpenHashMap cells = new Long2IntLinkedOpenHashMap();
        for (int j = -1; j <= 0; j++) {
            for (int i = -1; i <= 0; i++) {
                if (RefSeeds.kept(i + salt, j, alpha)) {
                    cells.put(MarkCracks.pack(i, j), SWIRL_COLOUR);
                }
            }
        }
        return cells;
    }
}
