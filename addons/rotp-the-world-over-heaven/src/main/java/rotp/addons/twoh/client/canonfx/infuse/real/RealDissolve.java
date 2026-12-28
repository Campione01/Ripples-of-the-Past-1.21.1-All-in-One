package rotp.addons.twoh.client.canonfx.infuse.real;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;

/**
 * The infuse dissolve's dust burning (CANON-FX.md 12.4.8), pure, per mote of the classic dust (the state both versions
 * share: where it sits in the body, when the front from the feet up releases it, how fast it rises and drifts, its
 * colour). Until released it is a flake of the body; at release its edge glows as an ember (blackbody 2100 K cooling to
 * 1100 K over 4 ticks, the glow gone in about 3), then it is ash: its colour darkened and greyed, a flake turning as it
 * drifts up on curl noise and shrinks; gone at 20 ticks. Gold motes are twinkling sparks. While it burns, heat shimmer
 * over the body and a warm light at its front.
 */
public final class RealDissolve {
    public static final float TICKS = 20.0F;
    public static final int GOLD = 0xF4C95D;
    public static final float PX = 1.0F / 16.0F;
    public static final float BODY_FLAKE = 1.2F * PX;
    public static final float SOFT = 0.02F;
    public static final float HEAT_TICKS = 16.0F;
    public static final float HEAT_PX = 1.3F;
    public static final float WARM_I = 0.9F;
    public static final float WARM_R0 = 0.6F;
    public static final float WARM_RMAX = 2.5F;
    public static final float WARM_KELVIN = 1900.0F;
    public static final float EMBER_HOT = 2100.0F;
    public static final float EMBER_COOL = 1100.0F;
    public static final float EMBER_COOL_TICKS = 4.0F;
    public static final float EMBER_FADE = 1.4F;
    public static final float EMBER_MIN = 0.08F;
    public static final float EMBER_I = 1.7F;
    public static final float SPARK_RADIUS = 0.035F;
    public static final float SPARK_I = 6.0F;

    /** What one mote draws now: kind 0 nothing, 1 body flake, 2 ash flake (and an ember when emberI > 0), 3 gold spark. */
    public record Mote(int kind, double x, double y, double z, float radius, float rot, float r, float g, float b, float alpha,
                       float emberI, float er, float eg, float eb) {}

    private static final Mote NONE = new Mote(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    private RealDissolve() {}

    /** A mote's spin, from its index in the dust (the classic dust has none). */
    public static float spin(int index) {
        return new CanonRandom(index * 0x9E3779B97F4A7C15L + 0x51ED27L).f() * 6.28F;
    }

    /**
     * The mote {@code index} of a dust whose feet are at (fx, fy, fz), at {@code t} ticks after the dissolve: its place in
     * the body (x, y, z), release tick, rise and drift per tick, colour.
     */
    public static Mote state(double fx, double fy, double fz, int index, float x, float y, float z, float release, float vy,
                             float drift, int rgb, float t) {
        if (t >= TICKS) {
            return NONE;
        }
        double age = Math.max(0.0, t - release);
        double life = TICKS - release;
        double k = age / Math.max(life, 1e-3);
        double cx = RealFxTables.fbm(x * 3.0, y * 3.0 + age * 0.08, 1.7, 3) - 0.5;
        double cz = RealFxTables.fbm(z * 3.0 + 5.0, y * 3.0 + age * 0.08, 3.1, 3) - 0.5;
        double c = 0.5 * (age / 10.0);
        double px = fx + x * (1 + age * 0.04) + drift * age + cx * c;
        double py = fy + y + vy * age;
        double pz = fz + z * (1 + age * 0.04) + cz * c;
        float[] col = ElectricColours.hexLinear(rgb);
        if (age <= 0.0) {
            return new Mote(1, px, py, pz, BODY_FLAKE, 0.0F, col[0], col[1], col[2], 1.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        }
        float size = (float) ((1.6 - 0.9 * k) * PX);
        if (rgb == GOLD) {
            float tw = Math.floorMod((long) Math.floor(t) + index, 3L) != 0 ? 1.0F : 0.45F;
            float[] gold = ElectricColours.hexUnit(GOLD);
            return new Mote(3, px, py, pz, SPARK_RADIUS, 0.0F, gold[0], gold[1], gold[2], (float) (SPARK_I * (1 - k) * tw),
                    0.0F, 0.0F, 0.0F, 0.0F);
        }
        float grey = (float) Math.min(1.0, age / 6.0);
        float lum = 0.2126F * col[0] + 0.7152F * col[1] + 0.0722F * col[2];
        float ar = col[0] * (1 - grey) + lum * 0.45F * grey;
        float ag = col[1] * (1 - grey) + lum * 0.45F * grey;
        float ab = col[2] * (1 - grey) + lum * 0.45F * grey;
        float rot = (float) (spin(index) + age * 0.4);
        float alpha = (float) Math.max(0.0, 1.0 - k * 0.8);
        double burn = Math.exp(-age / EMBER_FADE);
        if (burn <= EMBER_MIN) {
            return new Mote(2, px, py, pz, size, rot, ar, ag, ab, alpha, 0.0F, 0.0F, 0.0F, 0.0F);
        }
        float[] e = ElectricColours.blackbody(EMBER_HOT - (EMBER_HOT - EMBER_COOL) * Math.min(1.0, age / EMBER_COOL_TICKS));
        return new Mote(2, px, py, pz, size, rot, ar, ag, ab, alpha, (float) (EMBER_I * burn), e[0], e[1], e[2]);
    }

    /** The heat's strength at t: 1 at the dissolve, 0 from 16 ticks. */
    public static float heat(float t) {
        return t < HEAT_TICKS ? 1.0F - t / HEAT_TICKS : 0.0F;
    }

    /** The shimmer's box over a body w wide and h tall: {x0, y0, z0, x1, y1, z1} relative to the feet. */
    public static double[] heatBox(float w, float h) {
        double hw = Math.max(0.6, w);
        double hd = Math.max(0.4, w * 2.0 / 3.0);
        return new double[] {-hw, 0.3 * h, -hd, hw, 1.54 * h, hd};
    }

    /** Whether an eye at (x, y, z) from the feet is in that box, where the shimmer would bend all it sees. */
    public static boolean inside(double[] box, double x, double y, double z) {
        return x > box[0] && x < box[3] && y > box[1] && y < box[4] && z > box[2] && z < box[5];
    }

    /** Where the warm light sits: 0.41 h up, 0.4 block from the feet toward the eye (level). */
    public static double[] warmLight(double fx, double fy, double fz, float h, double eyeX, double eyeZ) {
        double dx = eyeX - fx;
        double dz = eyeZ - fz;
        double d = Math.hypot(dx, dz);
        double ux = d > 1e-6 ? dx / d : 0.0;
        double uz = d > 1e-6 ? dz / d : 0.0;
        return new double[] {fx + ux * 0.4, fy + 0.41 * h, fz + uz * 0.4};
    }
}
