package rotp.addons.twoh.client.canonfx.wind.real;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.fog.real.SmokeDraws;
import rotp.addons.twoh.client.canonfx.wind.MiniTornadoShapes;

/**
 * The realistic mini tornado's numbers (CANON-FX.md 13.2, second version; the owner, 2026-11-26: lighter, not
 * earth-yellow, no gold light inside, clearer whirlwind lines), pure. A faint layer of pale cool white-grey air
 * (whirlwind_mini.fsh, a volume pass) trailing behind four crisp spiral lines drawn as the shared line medium
 * (RealFxBatch.lineGlow with no light of its own, its colour the air lit by the sky): thinner with height, splitting at
 * the top; under a held body two turning ring arcs. Nothing here gives off light. The timeline, radius, height and
 * turning are the classic's (MiniTornadoShapes). The same numbers as the smoke lane's prototype mini_tornado_v2.py
 * (lines, hold_lines, line_shade, shaded_lines, line_uniforms, line_colour, march_steps).
 */
public final class RealMiniTornadoMath {
    public static final String PROGRAM = "whirlwind_mini";
    public static final float HEIGHT = MiniTornadoShapes.HEIGHT;
    public static final double W = 2.0 * Math.PI / MiniTornadoShapes.TURN_TICKS;
    public static final float SIGMA = 1.7F;
    public static final float PHASE_G = 0.1F;
    public static final int LINES = 4;
    /** Radians per block along the lines: 0.84 of a turn over the height. */
    public static final float LINE_TWIST = 1.5F;
    public static final float TAIL = 0.45F;
    public static final float FRONT = 0.06F;
    public static final float LINE_W = 0.018F;
    public static final float LINE_A = 0.7F;
    public static final float LINE_TONE = 0.8F;
    /** What a line keeps on the funnel's far side. */
    public static final float BACK = 0.45F;
    public static final float SPLIT = 0.8F;
    public static final float HOLD_LINE_W = 0.014F;
    /** The air and the lines thin within these distances of the eye (nothing within the first). */
    public static final float NEAR_FADE_IN = 1.0F;
    public static final float NEAR_FADE_OUT = 2.8F;
    public static final int AIR_RGB = 0xE4EAEF;
    public static final float HAZE_ALB = 0.55F;
    /** Linear (display to the power 2.2): the air; the haze's albedo; the grey dust it lifts at its foot. */
    public static final float[] AIR_LIN = lin(AIR_RGB);
    public static final float[] AIR_ALB = {AIR_LIN[0] * HAZE_ALB, AIR_LIN[1] * HAZE_ALB, AIR_LIN[2] * HAZE_ALB};
    public static final float[] GROUND_ALB = {(float) Math.pow(0.62, 2.2), (float) Math.pow(0.62, 2.2), (float) Math.pow(0.63, 2.2)};
    /** At most this many held bodies get a cushion in the haze (Held0-3). */
    public static final int HELD = 4;
    static final int FALLBACK_PER_LINE = 4;

    /** The march's step rule: at most {@code max} steps of {@code len} blocks, at least {@code min}. */
    public record Steps(int max, float len, int min) {}

    private RealMiniTornadoMath() {}

    static float[] lin(int rgb) {
        return new float[] {(float) Math.pow(((rgb >> 16) & 255) / 255.0, 2.2), (float) Math.pow(((rgb >> 8) & 255) / 255.0, 2.2),
                (float) Math.pow((rgb & 255) / 255.0, 2.2)};
    }

    static double smoothstep(double e0, double e1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - e0) / (e1 - e0)));
        return t * t * (3.0 - 2.0 * t);
    }

    /** Line k's own small offsets: its angle (a quarter turn apart, jittered), radius factor and height factor. */
    public static double[] lineFrame(int k, long seed) {
        CanonRandom rng = new CanonRandom(seed * 31L + k);
        double a = k * 2.0 * Math.PI / LINES + (rng.f() - 0.5) * 0.35;
        double rk = 1.0 + (rng.f() - 0.5) * 0.12;
        double hk = 0.9 + 0.1 * rng.f();
        return new double[] {a, rk, hk};
    }

    /** The funnel's radius at height h: 0.55 r at the ground to r at the top. */
    public static double radius(double r, double h) {
        return r * (0.55 + 0.45 * Math.max(0.0, Math.min(HEIGHT, h)) / HEIGHT);
    }

    /** Half the volume box's width round the axis. */
    public static double boxHalf(float r) {
        return r * 1.25 + 0.25;
    }

    /**
     * The spiral lines at tick t as segments relative to the centre on the ground: {ax, ay, az, bx, by, bz, width, i0,
     * i1}. Line k runs from 0.08 block up its helix (a turn in 6 ticks, 1.5 rad per block) to its own top (90-100 % of
     * 3.5, never over the risen height) in 16 segments; its strength rises in a wave (0.35 block a tick, so the climb
     * reads) and comes in over its first 0.25 block; over its last 0.8 block it splits in two that part by 0.2 rad,
     * flare 0.3 block out and fade to nothing.
     */
    public static List<float[]> lines(float r, float t, float live, long seed) {
        List<float[]> out = new ArrayList<>();
        float k = MiniTornadoShapes.fade(t, live);
        if (k <= 0.0F) {
            return out;
        }
        double top = MiniTornadoShapes.reach(t);
        for (int i = 0; i < LINES; i++) {
            double[] fr = lineFrame(i, seed);
            double hTop = Math.min(HEIGHT * fr[2], top);
            if (hTop <= 0.2) {
                continue;
            }
            double hSplit = hTop - SPLIT;
            double hMain = Math.max(0.08, hSplit);
            for (int j = 0; j < 16; j++) {
                double a = 0.08 + (hMain - 0.08) * j / 16.0;
                double b = 0.08 + (hMain - 0.08) * (j + 1) / 16.0;
                double wd = LINE_W * (1.0 - 0.45 * b / HEIGHT);
                out.add(segment(at(r, t, fr, a, 0.0, 0.0), at(r, t, fr, b, 0.0, 0.0), wd, strength(k, t, a), strength(k, t, b)));
            }
            double h0 = Math.max(hSplit, 0.08);
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                for (int j = 0; j < 6; j++) {
                    double a = h0 + (hTop - h0) * j / 6.0;
                    double b = h0 + (hTop - h0) * (j + 1) / 6.0;
                    double ua = j / 6.0;
                    double ub = (j + 1) / 6.0;
                    double wd = LINE_W * (1.0 - 0.45 * b / HEIGHT) * 0.65;
                    out.add(segment(at(r, t, fr, a, sgn * 0.1 * ua, 0.3 * ua * ua), at(r, t, fr, b, sgn * 0.1 * ub, 0.3 * ub * ub), wd,
                            strength(k, t, a) * (1.0 - ua), strength(k, t, b) * (1.0 - ub)));
                }
            }
        }
        return out;
    }

    private static double[] at(double r, double t, double[] fr, double h, double spread, double flare) {
        double rr = radius(r, h) * fr[1] + flare;
        double a = fr[0] + W * t + LINE_TWIST * h + spread;
        return new double[] {Math.cos(a) * rr, h, Math.sin(a) * rr};
    }

    private static double strength(double k, double t, double h) {
        double wave = 0.75 + 0.25 * Math.cos(2.0 * Math.PI * (h - MiniTornadoShapes.RISE_PER_TICK * t) / 1.1);
        return k * Math.min(1.0, (h - 0.08) / 0.25) * wave;
    }

    private static float[] segment(double[] a, double[] b, double width, double i0, double i1) {
        return new float[] {(float) a[0], (float) a[1], (float) a[2], (float) b[0], (float) b[1], (float) b[2], (float) width,
                (float) i0, (float) i1};
    }

    /**
     * Under a held body (feet relative to the centre, half width, lift above the ground) two arcs of a thin ring (140
     * degrees each) turning once in 4 ticks, tapered from tail to head so the turning reads; segments as {@link #lines}.
     */
    public static List<float[]> holdLines(double[] feet, double halfWidth, double lift, float t, float live) {
        List<float[]> out = new ArrayList<>();
        float k = MiniTornadoShapes.fade(t, live);
        if (k <= 0.0F || lift < MiniTornadoShapes.MIN_LIFT) {
            return out;
        }
        double rad = halfWidth + 0.16;
        double sk = k * Math.min(1.0, lift / 0.4);
        for (int half = 0; half < 2; half++) {
            double base = half * Math.PI + 2.0 * Math.PI * t / 4.0;
            double[][] pts = new double[9][];
            for (int s = 0; s < 9; s++) {
                double a = base + s * Math.toRadians(140.0) / 8.0;
                pts[s] = new double[] {feet[0] + Math.cos(a) * rad, feet[1] - 0.03, feet[2] + Math.sin(a) * rad};
            }
            for (int s = 0; s < 8; s++) {
                out.add(segment(pts[s], pts[s + 1], HOLD_LINE_W, sk * s / 8.0, sk * (s + 1) / 8.0));
            }
        }
        return out;
    }

    /**
     * What a line keeps at p (relative to the centre) seen from the eye (the same): thinned near the eye as the haze,
     * and down to {@link #BACK} on the funnel's far side (the line layer goes over the haze, so the far half of the
     * spiral would read as bright as the near half and the turns would cross as an X).
     */
    public static double lineShade(double px, double py, double pz, double[] eye) {
        double dx = px - eye[0];
        double dy = py - eye[1];
        double dz = pz - eye[2];
        double near = smoothstep(NEAR_FADE_IN, NEAR_FADE_OUT, Math.sqrt(dx * dx + dy * dy + dz * dz));
        double no = Math.hypot(px, pz);
        double ns = Math.hypot(eye[0], eye[2]);
        double facing = no > 1.0E-6 && ns > 1.0E-6 ? (px * eye[0] + pz * eye[2]) / (no * ns) : 1.0;
        return near * (BACK + (1.0 - BACK) * smoothstep(-0.4, 0.4, facing));
    }

    /**
     * Every line segment as drawn: the spiral lines and the held bodies' ring arcs ({feet x, y, z, half width, lift},
     * relative to the centre), each end's intensity times {@link #lineShade}; those under 1 % at both ends dropped.
     */
    public static List<float[]> shadedLines(float r, float t, float live, long seed, List<double[]> held, double[] eye) {
        List<float[]> segs = lines(r, t, live, seed);
        for (double[] h : held) {
            segs.addAll(holdLines(new double[] {h[0], h[1], h[2]}, h[3], h[4], t, live));
        }
        List<float[]> out = new ArrayList<>();
        for (float[] s : segs) {
            float i0 = (float) (s[7] * lineShade(s[0], s[1], s[2], eye));
            float i1 = (float) (s[8] * lineShade(s[3], s[4], s[5], eye));
            if (Math.max(i0, i1) > 0.01F) {
                float[] c = s.clone();
                c[7] = i0;
                c[8] = i1;
                out.add(c);
            }
        }
        return out;
    }

    /**
     * The haze's per-line numbers as the shader takes them (Line0-3): the line's angle at the ground now (its own angle
     * plus w t, reduced to [0, 2 pi) here so the shader's float stays precise), its radius factor, its height factor.
     */
    public static float[] lineUniforms(float t, long seed) {
        float[] out = new float[LINES * 3];
        for (int i = 0; i < LINES; i++) {
            double[] fr = lineFrame(i, seed);
            double a = fr[0] + W * t;
            a -= 2.0 * Math.PI * Math.floor(a / (2.0 * Math.PI));
            out[i * 3] = (float) a;
            out[i * 3 + 1] = (float) fr[1];
            out[i * 3 + 2] = (float) fr[2];
        }
        return out;
    }

    /** cos and sin of the noise's turn w t (a turn in 6 ticks), reduced here. */
    public static float[] turn(float t) {
        double a = Math.IEEEremainder(W * t, 2.0 * Math.PI);
        return new float[] {(float) Math.cos(a), (float) Math.sin(a)};
    }

    /** The line medium's colour: the air lit as the shared smoke puffs are (ambient + 0.6 sun x (0.5 + 0.5 up)), x 0.8. */
    public static float[] lineColour(float[] sunDir, float[] sun, float[] ambient) {
        double up = Math.max(0.0, sunDir[1]);
        float[] out = new float[3];
        for (int c = 0; c < 3; c++) {
            out[c] = (float) (AIR_LIN[c] * (ambient[c] + sun[c] * (0.5 + 0.5 * up) * 0.6) * LINE_TONE);
        }
        return out;
    }

    /**
     * The march's steps for the eye {@code axis} blocks from the funnel's axis: near it (the user barraging stands at the
     * funnel's edge and the whole frame is marched, the near part thinned to nothing) 16 of 0.16 block, at least 6; from
     * 4 blocks out 24 of 0.12, at least 8; smooth between 2.5 and 4. budget step 1: at most 16 of at least 0.16.
     */
    public static Steps marchSteps(double axis, int budgetStep) {
        double k = smoothstep(2.5, 4.0, axis);
        int max = (int) Math.rint(16.0 + 8.0 * k);
        double len = 0.16 - 0.04 * k;
        int min = (int) Math.rint(6.0 + 2.0 * k);
        if (budgetStep >= 1) {
            max = Math.min(max, 16);
            len = Math.max(len, 0.16);
            min = Math.min(min, 6);
        }
        return new Steps(max, (float) len, min);
    }

    /**
     * A mini tornado past the whirlwind volume cap: the air as a few faint puffs riding each line (the lines are drawn
     * as always), positions relative to the centre, albedo the haze's, not yet lit.
     */
    public static List<SmokeDraws.Smoke> fallback(float r, float t, float live, long seed) {
        List<SmokeDraws.Smoke> out = new ArrayList<>();
        float k = MiniTornadoShapes.fade(t, live);
        if (k <= 0.0F) {
            return out;
        }
        double top = MiniTornadoShapes.reach(t);
        for (int i = 0; i < LINES; i++) {
            double[] fr = lineFrame(i, seed);
            for (int j = 0; j < FALLBACK_PER_LINE; j++) {
                double h = (j + 0.5) * top / FALLBACK_PER_LINE;
                double[] p = at(r, t, fr, h, -0.25, 0.0);
                out.add(new SmokeDraws.Smoke(p[0], p[1], p[2], (float) (0.3 * radius(r, h)), AIR_ALB[0], AIR_ALB[1], AIR_ALB[2],
                        0.12F * k, (int) Math.floorMod(seed + i * 5L + j, 16L), (float) (fr[0] + W * t), 0.2F));
            }
        }
        return out;
    }
}
