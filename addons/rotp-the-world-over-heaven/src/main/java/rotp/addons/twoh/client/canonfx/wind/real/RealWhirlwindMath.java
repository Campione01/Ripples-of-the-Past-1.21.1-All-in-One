package rotp.addons.twoh.client.canonfx.wind.real;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.fog.real.SmokeDraws;
import rotp.addons.twoh.client.canonfx.wind.WindShapes;

/**
 * The realistic whirlwind's numbers (CANON-FX.md 12.4.2), pure: what the volume pass gets at a moment of the classic
 * timeline (WindShapes: the lead-in ring 0.6 r to r, the column's fade), the debris (small blocks of the ground carried
 * round the funnel, tumbling; world geometry), and the plain puffs that stand in for a funnel past the volume cap.
 * realm/tools/realfx_items.py draw_whirlwind, the same random sequences.
 */
public final class RealWhirlwindMath {
    public static final float HEIGHT = 7.0F;
    public static final double W = 2.0 * Math.PI / WindShapes.TURN_TICKS;
    public static final double TWIST = 0.5;
    public static final double LEAD_SPIN = 0.35;
    public static final int VOLUMES = 6;
    public static final int VOLUMES_REDUCED = 4;
    public static final int DEBRIS = 26;
    public static final int LEAD_DEBRIS = 8;
    public static final double PX = 1.0 / 16.0;
    public static final int KIND_TOP = 0;
    public static final int KIND_UNDER = 1;
    static final int FALLBACK_BANDS = 3;
    static final int FALLBACK_PER_BAND = 6;
    static final float[] DUST_PALE = {0.45626346F, 0.40086363F, 0.30167657F};
    static final float[] DUST_GROUND = {0.16428423F, 0.09930010F, 0.04329769F};

    private RealWhirlwindMath() {}

    /**
     * One volume draw. mode 0 the funnel, 1 the lead-in ring; clock in ticks (tc, or t in the lead-in); turn the cos and
     * sin of the turning angle (w tc, or 0.35 t), reduced here so the shader's float stays precise; the bounding box's
     * corners relative to the cast point.
     */
    public record Volume(int mode, float clock, float turnCos, float turnSin, float fade, float ringR, float pulse,
                         double[] lo, double[] hi) {}

    /** A debris cube: centre relative to the cast point, edge in blocks, rotations about x then y, kind, opacity. */
    public record Cube(double x, double y, double z, double size, double rotX, double rotY, int kind, float alpha) {}

    /** How many whirlwinds are drawn as volumes (the nearest): 6, 4 once the budget stepped down. */
    public static int volumeCap(int budgetLevel) {
        return budgetLevel <= 0 ? VOLUMES : VOLUMES_REDUCED;
    }

    /** The lead-in's pulse: 1 for 2 ticks of every 5, else 0.35. */
    public static float leadPulse(float t) {
        return Math.floorMod((long) Math.floor(t), 5L) < 2 ? 1.0F : 0.35F;
    }

    /** The volume at t ticks after the cast, or null when the whirlwind shows nothing. */
    public static Volume volume(float r, float t, int lead, int live) {
        if (t < 0.0F) {
            return null;
        }
        if (t < lead) {
            float rr = WindShapes.ringRadius(r, t, lead);
            double a = Math.IEEEremainder(LEAD_SPIN * t, 2.0 * Math.PI);
            double e = rr + 0.6;
            return new Volume(1, t, (float) Math.cos(a), (float) Math.sin(a), 1.0F, rr, leadPulse(t),
                    new double[] {-e, -0.1, -e}, new double[] {e, 0.9, e});
        }
        float tc = t - lead;
        float fade = WindShapes.columnFade(tc, live);
        if (fade <= 0.0F) {
            return null;
        }
        double a = Math.IEEEremainder(W * tc, 2.0 * Math.PI);
        double e = r * 1.5 + 0.3;
        return new Volume(0, tc, (float) Math.cos(a), (float) Math.sin(a), fade, 0.0F, 1.0F,
                new double[] {-e, -0.1, -e}, new double[] {e, HEIGHT, e});
    }

    /**
     * The debris at t ticks after the cast. In the lead-in: 8 bits of the ground hopping round the ring (sizes from
     * leadSeed + the tick + 40); in the column: 26 cubes riding the funnel, rising 0.3 a tick and wrapping at 5.95 blocks
     * (sizes and places from seed + 5), as opaque as the column's fade.
     */
    public static List<Cube> debris(long seed, long leadSeed, float r, float t, int lead, int live) {
        List<Cube> out = new ArrayList<>();
        if (t < 0.0F) {
            return out;
        }
        if (t < lead) {
            double rr = WindShapes.ringRadius(r, t, lead);
            float pulse = leadPulse(t);
            CanonRandom rng = new CanonRandom(leadSeed + (long) Math.floor(t) + 40L);
            for (int i = 0; i < LEAD_DEBRIS; i++) {
                double a = 2.0 * Math.PI * i / LEAD_DEBRIS + 0.3 + t * LEAD_SPIN;
                double hop = 0.05 + 0.3 * Math.abs(Math.sin(t * 0.9 + i)) * pulse;
                double size = (1 + (int) (rng.f() * 2.0)) * PX;
                out.add(new Cube(Math.cos(a) * rr, hop, Math.sin(a) * rr, size, t * 0.7 + i, i * 1.3,
                        i % 2 == 0 ? KIND_TOP : KIND_UNDER, 1.0F));
            }
            return out;
        }
        float tc = t - lead;
        if (tc > live) {
            return out;
        }
        float fade = WindShapes.columnFade(tc, live);
        CanonRandom rng = new CanonRandom(seed + 5L);
        for (int i = 0; i < DEBRIS; i++) {
            double ph = rng.f() * 2.0 * Math.PI;
            double h0 = (double) rng.f() * HEIGHT * 0.8;
            double h = (h0 + 0.3 * tc) % (HEIGHT * 0.85);
            double rad = r * (0.55 + 0.45 * h / HEIGHT) * (1.0 + 0.25 * rng.f());
            double ang = ph + W * tc * 0.9 + TWIST * h;
            double size = (1 + (int) (rng.f() * 3.0)) * PX;
            int kind = rng.f() < 0.45 ? KIND_TOP : KIND_UNDER;
            out.add(new Cube(Math.cos(ang) * rad, h, Math.sin(ang) * rad, size, tc * 0.9 + i, tc * 0.6 + i * 2.1, kind,
                    fade));
        }
        return out;
    }

    /**
     * The 8 corners of a cube relative to the cast point, index sx + 2 sy + 4 sz (0 for -, 1 for +): turned by rotX about
     * x, then by rotY about y (realfx_items.lit_cube: R = Rb Ra).
     */
    public static double[][] corners(Cube c) {
        double ca = Math.cos(c.rotX()), sa = Math.sin(c.rotX());
        double cb = Math.cos(c.rotY()), sb = Math.sin(c.rotY());
        double h = c.size() / 2.0;
        double[][] out = new double[8][];
        for (int i = 0; i < 8; i++) {
            double x = ((i & 1) == 0 ? -h : h), y = ((i & 2) == 0 ? -h : h), z = ((i & 4) == 0 ? -h : h);
            double y1 = ca * y - sa * z, z1 = sa * y + ca * z;
            out[i] = new double[] {c.x() + cb * x + sb * z1, c.y() + y1, c.z() - sb * x + cb * z1};
        }
        return out;
    }

    /**
     * A funnel past the volume cap as plain dust puffs: three bands of six puffs riding the helix (rising 0.45 a tick,
     * turning with the funnel), thinning at the top; the column's fade. Positions relative to the cast point, albedo
     * by height as the volume's, not yet lit.
     */
    public static List<SmokeDraws.Smoke> fallback(float r, float tc, float fade, long seed) {
        List<SmokeDraws.Smoke> out = new ArrayList<>();
        if (fade <= 0.0F) {
            return out;
        }
        for (int band = 0; band < FALLBACK_BANDS; band++) {
            for (int j = 0; j < FALLBACK_PER_BAND; j++) {
                double h = (j * HEIGHT / FALLBACK_PER_BAND + 0.45 * tc) % HEIGHT;
                double rad = r * (0.55 + 0.45 * h / HEIGHT);
                double ang = band * 2.0 * Math.PI / FALLBACK_BANDS + W * tc + TWIST * h;
                float k = (float) (0.65 * Math.exp(-h / 1.4));
                float top = 1.0F - smoothstep(HEIGHT - 2.0F, HEIGHT, (float) h);
                out.add(new SmokeDraws.Smoke(Math.cos(ang) * rad, h, Math.sin(ang) * rad, (float) (0.35 + 0.2 * h / HEIGHT) * r / 2.0F,
                        DUST_PALE[0] * (1 - k) + DUST_GROUND[0] * k, DUST_PALE[1] * (1 - k) + DUST_GROUND[1] * k,
                        DUST_PALE[2] * (1 - k) + DUST_GROUND[2] * k, 0.55F * fade * top,
                        (int) Math.floorMod(seed + band * 7L + j, 16L), (float) ang, 0.25F));
            }
        }
        return out;
    }

    /** A lead-in ring past the volume cap: eight dust puffs low on the ring, kicked up with the pulse. Not yet lit. */
    public static List<SmokeDraws.Smoke> leadFallback(float r, float t, int lead, long seed) {
        List<SmokeDraws.Smoke> out = new ArrayList<>();
        double rr = WindShapes.ringRadius(r, t, lead);
        float pulse = leadPulse(t);
        for (int i = 0; i < LEAD_DEBRIS; i++) {
            double a = 2.0 * Math.PI * i / LEAD_DEBRIS + LEAD_SPIN * t;
            out.add(new SmokeDraws.Smoke(Math.cos(a) * rr, 0.08 + 0.1 * pulse, Math.sin(a) * rr, 0.22F + 0.1F * pulse,
                    DUST_GROUND[0] * 1.1F, DUST_GROUND[1] * 1.1F, DUST_GROUND[2] * 1.1F, 0.35F + 0.3F * pulse,
                    (int) Math.floorMod(seed + i, 16L), (float) a, 0.15F));
        }
        return out;
    }

    static float smoothstep(float e0, float e1, float x) {
        float t = Math.max(0.0F, Math.min(1.0F, (x - e0) / (e1 - e0)));
        return t * t * (3.0F - 2.0F * t);
    }
}
