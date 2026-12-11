package rotp.addons.twoh.client.canonfx.fog.real;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.fog.FogShapes;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;

/**
 * The realistic erosion's numbers (CANON-FX.md 12.4.6), pure. The vapour: each wisp leaves the body's surface and rises
 * as three soft puffs one above the other (0.04 block a tick, swaying on the noise, 0.14 growing to 0.42, gone after 24
 * ticks; one in four dark violet). The wisp of a death: a hot pale soul with a violet halo and light, on the classic arc
 * (ErosionWisp.arc: lifted 1.5 at the middle), a trail of thin black smoke and a trail of violet light behind it; with a
 * corpse part a gold glint 3 ticks behind, twinkling with a four-point flare; at the arrival eight motes and a faint
 * flash (the classic's 6 ticks). realm/tools/realfx_items.py draw_vapour, draw_wisp.
 */
public final class RealErosionMath {
    public static final float VAPOUR_LIFE = 24.0F;
    public static final float VAPOUR_RISE = 0.04F;
    public static final int VAPOUR_PUFFS = 3;
    public static final int WISPS_PER_SPAWN = 3;
    public static final int VAPOUR_CAP = 480;
    public static final float SURFACE = 0.08F;
    public static final float[] VAPOUR_BLACK = {0.00137320F, 0.00084049F, 0.00205084F};
    public static final float[] VAPOUR_VIOLET = {0.01774451F, 0.00287883F, 0.03575443F};
    public static final float[] SOUL_CORE = {0.89938451F, 0.82772579F, 1.0F};
    public static final float[] SOUL_HALO = {0.46474113F, 0.26735806F, 1.0F};
    public static final float[] GOLD = {1.0F, 0.65279032F, 0.11978567F};
    public static final float[] GOLD_FLARE = {1.0F, 0.79167419F, 0.47187140F};
    public static final int TRAIL_SMOKE = 14;
    public static final int TRAIL_LIGHT = 10;
    public static final float LIFT = 1.5F;
    public static final float GOLD_DELAY = 3.0F;
    public static final float ARRIVAL_TICKS = 6.0F;

    private RealErosionMath() {}

    /** A wisp of vapour: where it left the body, when, its colour (violet or black) and its puffs' seed. */
    public record VapourWisp(double x, double y, double z, float born, boolean violet, int seed) {}

    /** The three puffs of a wisp at {@code now}; empty once it is gone. Albedo not yet lit. */
    public static List<SmokeDraws.Smoke> vapour(VapourWisp w, float now) {
        List<SmokeDraws.Smoke> out = new ArrayList<>(VAPOUR_PUFFS);
        double age = now - w.born();
        if (age < 0.0 || age >= VAPOUR_LIFE) {
            return out;
        }
        double k = age / VAPOUR_LIFE;
        float[] col = w.violet() ? VAPOUR_VIOLET : VAPOUR_BLACK;
        for (int j = 0; j < VAPOUR_PUFFS; j++) {
            double sx = RealFxTables.fbm(w.x(), w.y() + age * 0.04 + j, age * 0.05, 3) - 0.5;
            double sz = RealFxTables.fbm(w.z() + 3.0, w.y() + j, age * 0.05, 3) - 0.5;
            double sway = 0.45 * (age / VAPOUR_LIFE + 0.1 * j);
            double px = w.x() + sx * sway;
            double py = w.y() + 0.04 * age + j * 0.11 * (0.4 + k);
            double pz = w.z() + sz * sway;
            double r = (0.14 + 0.28 * Math.pow(k, 0.7)) * (1.0 - 0.22 * j);
            double alpha = 0.8 * Math.pow(1.0 - k, 0.9) * (1.0 - 0.25 * j);
            out.add(new SmokeDraws.Smoke(px, py, pz, (float) r, col[0], col[1], col[2], (float) alpha, w.seed() * 3 + j,
                    (float) (age * 0.1), 0.15F));
        }
        return out;
    }

    /**
     * A puff as an eye (dx, dy, dz) away sees it: faded near the eye (FogShapes.vapourEyeFade, none within 0.6 block, all
     * from 1.5), null when under FogShapes.EYE_DROP. The vapour rises off the body's own surface, so in first person a
     * player's own puffs are all within reach of his eye.
     */
    public static SmokeDraws.Smoke nearEye(SmokeDraws.Smoke s, double dx, double dy, double dz) {
        float k = FogShapes.vapourEyeFade(Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (k < FogShapes.EYE_DROP) {
            return null;
        }
        return k >= 1.0F ? s : new SmokeDraws.Smoke(s.x(), s.y(), s.z(), s.radius(), s.r(), s.g(), s.b(), s.alpha() * k, s.seed(),
                s.rot(), s.soft());
    }

    /**
     * Where a wisp leaves a body: on its surface (half its width plus 0.08 out from its axis) in the direction of the
     * vanilla spawn point, at that point's height kept 0.2 over the feet and under the head.
     */
    public static double[] onSurface(double axisX, double feetY, double axisZ, double width, double height, double x, double y,
                                     double z, double turn) {
        double a = Math.atan2(z - axisZ, x - axisX) + turn;
        double r = width / 2.0 + SURFACE;
        double yy = Math.max(feetY + 0.2, Math.min(feetY + Math.max(0.2, height), y));
        return new double[] {axisX + Math.cos(a) * r, yy, axisZ + Math.sin(a) * r};
    }

    /** The classic arc (ErosionWisp.arc): a quadratic from a to b, its middle lifted 1.5. */
    public static double[] arc(double[] a, double[] b, double k) {
        double mx = (a[0] + b[0]) / 2.0, my = (a[1] + b[1]) / 2.0 + LIFT, mz = (a[2] + b[2]) / 2.0;
        double u = 1.0 - k;
        return new double[] {u * u * a[0] + 2.0 * u * k * mx + k * k * b[0], u * u * a[1] + 2.0 * u * k * my + k * k * b[1],
                u * u * a[2] + 2.0 * u * k * mz + k * k * b[2]};
    }

    /** One frame of a death's wisp. */
    public record Soul(List<SmokeDraws.Smoke> smoke, List<SmokeDraws.Glow> glows, List<SmokeDraws.Line> lines,
                       List<SmokeDraws.Light> lights) {}

    /**
     * The wisp at t ticks after the death, flying {@code duration} ticks from {@code from} to {@code to}. fade: 1 with
     * the eroder in sight, else 1 - k (the classic: it rises and fades); arrival only with the eroder. camRight, camUp:
     * the camera's axes for the gold flare.
     */
    public static Soul soul(double[] from, double[] to, float t, float duration, boolean corpse, boolean eroder,
                            double[] camRight, double[] camUp) {
        List<SmokeDraws.Smoke> smoke = new ArrayList<>();
        List<SmokeDraws.Glow> glows = new ArrayList<>();
        List<SmokeDraws.Line> lines = new ArrayList<>();
        List<SmokeDraws.Light> lights = new ArrayList<>();
        double k = Math.min(1.0, t / (double) duration);
        float fade = eroder ? 1.0F : (float) Math.max(0.0, 1.0 - k);
        if (fade <= 0.0F) {
            return new Soul(smoke, glows, lines, lights);
        }
        double[] head = arc(from, to, k);
        for (int i = 0; i < TRAIL_SMOKE; i++) {
            double kk = k - (i + 1) * 0.03;
            if (kk <= 0.0) {
                break;
            }
            double[] p = arc(from, to, kk);
            smoke.add(new SmokeDraws.Smoke(p[0], p[1], p[2], (float) (0.12 + 0.025 * i), VAPOUR_BLACK[0], VAPOUR_BLACK[1],
                    VAPOUR_BLACK[2], (float) (0.75 * (1.0 - i / (double) TRAIL_SMOKE)) * fade, 50 + i, 0.0F, 0.1F));
        }
        if (k < 1.0) {
            double[] prev = null;
            float prevI = 0.0F;
            for (int j = 0; j < TRAIL_LIGHT; j++) {
                double[] p = arc(from, to, Math.max(0.0, k - j * 0.02));
                float inten = 0.8F * (1.0F - j / (float) (TRAIL_LIGHT - 1));
                if (prev != null) {
                    lines.add(new SmokeDraws.Line(prev[0], prev[1], prev[2], p[0], p[1], p[2], SOUL_HALO[0], SOUL_HALO[1],
                            SOUL_HALO[2], 0.0F, 0.01F, SOUL_HALO[0], SOUL_HALO[1], SOUL_HALO[2], 0.7F * fade, 0.08F, prevI, inten));
                }
                prev = p;
                prevI = inten;
            }
            glows.add(new SmokeDraws.Glow(head[0], head[1], head[2], 0.18F, SOUL_CORE[0], SOUL_CORE[1], SOUL_CORE[2], 10.0F * fade));
            glows.add(new SmokeDraws.Glow(head[0], head[1], head[2], 0.7F, SOUL_HALO[0], SOUL_HALO[1], SOUL_HALO[2], 1.3F * fade));
            lights.add(new SmokeDraws.Light(head[0], head[1], head[2], SOUL_HALO[0], SOUL_HALO[1], SOUL_HALO[2], 0.9F * fade,
                    0.7F, 3.0F));
        }
        if (corpse) {
            double kg = Math.min(1.0, Math.max(0.0, (t - GOLD_DELAY) / duration));
            if (kg > 0.0 && kg < 1.0) {
                double[] g = arc(from, to, kg);
                float tw = Math.floorMod((long) Math.floor(t), 2L) == 0 ? 1.0F : 0.5F;
                glows.add(new SmokeDraws.Glow(g[0], g[1], g[2], 0.09F, GOLD[0], GOLD[1], GOLD[2], 10.0F * tw * fade));
                glows.add(new SmokeDraws.Glow(g[0], g[1], g[2], 0.35F, GOLD[0], GOLD[1], GOLD[2], 0.6F * tw * fade));
                for (double[] ax : new double[][] {camRight, camUp}) {
                    double ex = ax[0] * 0.22 * tw, ey = ax[1] * 0.22 * tw, ez = ax[2] * 0.22 * tw;
                    lines.add(flare(g[0] - ex, g[1] - ey, g[2] - ez, g[0], g[1], g[2], tw * fade, 0.0F, 1.0F));
                    lines.add(flare(g[0], g[1], g[2], g[0] + ex, g[1] + ey, g[2] + ez, tw * fade, 1.0F, 0.0F));
                }
            }
        }
        if (k >= 1.0 && eroder) {
            float a = (float) Math.max(0.0, 1.0 - (t - duration) / ARRIVAL_TICKS);
            if (a > 0.0F) {
                for (int i = 0; i < 8; i++) {
                    double ang = 2.0 * Math.PI * i / 8;
                    glows.add(new SmokeDraws.Glow(to[0] + Math.cos(ang) * 0.4, to[1] + 0.15 * Math.sin(3.0 * ang),
                            to[2] + Math.sin(ang) * 0.4, 0.04F, SOUL_CORE[0], SOUL_CORE[1], SOUL_CORE[2], 4.0F * a));
                }
                glows.add(new SmokeDraws.Glow(to[0], to[1], to[2], 0.7F, SOUL_HALO[0], SOUL_HALO[1], SOUL_HALO[2], 0.35F * a));
            }
        }
        return new Soul(smoke, glows, lines, lights);
    }

    private static SmokeDraws.Line flare(double ax, double ay, double az, double bx, double by, double bz, float tw, float i0,
                                         float i1) {
        return new SmokeDraws.Line(ax, ay, az, bx, by, bz, GOLD_FLARE[0], GOLD_FLARE[1], GOLD_FLARE[2], 3.0F * tw, 0.006F,
                GOLD[0], GOLD[1], GOLD[2], 0.0F, 0.02F, i0, i1);
    }
}
