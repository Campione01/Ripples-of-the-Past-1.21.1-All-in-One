package rotp.addons.twoh.client.env;

import java.util.function.BiPredicate;

/**
 * The numbers of the environment rules' picture (ADDENDUM-52 section 3; the gate's prototype env_mock.py), pure: the
 * classic precipitation columns (vanilla's near ones, a weather rule's far ones), the classic time curtain, the
 * realistic media and relight, the realm's veil. Every number here is the prototype's.
 */
public final class EnvLook {
    // ---- classic precipitation ----
    /** Far columns of a weather rule: their opacity before the fade, rain and snow. */
    public static final float FAR_RAIN = 0.85F;
    public static final float FAR_SNOW = 0.8F;
    /** They lose this much by FAR_COLUMNS and grow 0.4 block taller per block past the near square. */
    public static final float FAR_FADE = 0.6F;
    public static final float FAR_GROWTH = 0.4F;

    // ---- classic time curtain ----
    public static final float CURTAIN_HEIGHT = 14.0F;
    public static final float CURTAIN_ALPHA = 0.22F;
    public static final float CURTAIN_POWER = 1.3F;
    public static final double CURTAIN_RANGE = 48.0;
    /** Its texels: 1/16 block along the wall, 1/4 up; the flicker per 2 texels, every 4 ticks, 7 rows on. */
    public static final int CURTAIN_U = 16;
    public static final int CURTAIN_V = 4;
    public static final int CURTAIN_TICKS = 4;
    public static final int CURTAIN_STEP = 7;

    // ---- realistic ----
    public static final float RELIGHT_MIN = 0.25F;
    /** Ruling 4 (2026-11-27): was 2.5, a pack's night frame read as glowing. */
    public static final float RELIGHT_MAX = 1.5F;
    /** Which side of a wall a scene point is on: smoothed over 1.5 blocks. */
    public static final float SIDE_HALF = 0.75F;
    public static final float BAND = 0.55F;
    public static final float BAND_LOW = 0.03F;
    public static final float BAND_HIGH = 0.21F;
    public static final float RAIN_SIGMA = 0.025F;
    public static final float RAIN_H = 26.0F;
    public static final float THUNDER_SIGMA = 0.034F;
    public static final float SNOW_SIGMA = 0.028F;
    public static final float SNOW_H = 24.0F;
    public static final float TIME_SIGMA = 0.03F;
    public static final float TIME_H = 40.0F;
    /** The thunder rule's flash in its medium and on its drops. */
    public static final float[] FLASH_HAZE = {0.55F * 0.22F, 0.6F * 0.22F, 0.75F * 0.22F};
    public static final float FLASH_DROP = 0.25F;
    /** Strong gravity's pressed dust: optical depth per block, at most 3 blocks of it, within 14 blocks (10 to 14). */
    public static final float DUST_SIGMA = 0.45F;
    public static final float DUST_SEG = 3.0F;
    public static final float DUST_NEAR = 10.0F;
    public static final float DUST_FAR = 14.0F;
    /** Drops: one in most cells within 24 blocks, up to 14 above the camera, 8 blocks/s, 0.9 block long, 8 % tilt. */
    public static final int RAIN_RADIUS = 24;
    public static final int RAIN_ABOVE = 14;
    public static final float RAIN_DENSITY = 0.85F;
    public static final float RAIN_SPEED = 8.0F;
    public static final float RAIN_LEN = 0.9F;
    public static final float RAIN_TILT = 0.072F;
    public static final float RAIN_ALPHA = 0.42F;
    public static final float RAIN_FADE0 = 6.0F;
    public static final float RAIN_FADE1 = 40.0F;
    /** Flakes: within 20 blocks, up to 12 above, 1 block/s, swaying 0.3, 0.04-0.07 across, 0.85 near. */
    public static final int SNOW_RADIUS = 20;
    public static final int SNOW_ABOVE = 12;
    public static final float SNOW_DENSITY = 0.22F;
    public static final float SNOW_ALPHA = 0.85F;
    public static final float SNOW_FADE0 = 8.0F;
    public static final float SNOW_FADE1 = 30.0F;
    /** Flakes and motes fade out nearer than 1.5 blocks to the eye, gone at 0.5 (no blot across the view; phase B). */
    public static final float EYE_NEAR0 = 0.5F;
    public static final float EYE_NEAR1 = 1.5F;
    /** The ground's dust and a few grass bits (classic motes), display values. */
    public static final int DUST = 0xC9C1AE;
    public static final int DUST_GRASS = 0x6E9A42;

    // ---- the realm ----
    /** A time other than the realm's midnight lays that time's vanilla sky over it (ruling 6: 0.65; half on the floor). */
    public static final float VEIL = 0.65F;
    public static final float VEIL_FLOOR = 0.5F;
    /** Rain and thunder grey the realm's sky (half on the floor), a flash whitens it. */
    public static final float GREY_RAIN = 0.75F;
    public static final float GREY_THUNDER = 0.6F;
    public static final float FLASH_WHITE = 0.45F;
    /** The overworld's plains colours: the day sky the veil shows. */
    public static final int VEIL_SKY = 0x78A7FF;
    public static final int VEIL_FOG = 0xC0D8FF;

    private EnvLook() {}

    public static float smoothstep(float e0, float e1, float x) {
        float t = Math.max(0.0F, Math.min(1.0F, (x - e0) / (e1 - e0)));
        return t * t * (3.0F - 2.0F * t);
    }

    /** A near column's opacity as vanilla's (distance over the precipitation radius l). */
    public static float nearRain(float dist, int l, float level) {
        float f = dist / l;
        return ((1.0F - f * f) * 0.5F + 0.5F) * level;
    }

    public static float nearSnow(float dist, int l, float level) {
        float f = dist / l;
        return ((1.0F - f * f) * 0.3F + 0.5F) * level;
    }

    /** A far column's opacity at its foot (its top is 0). */
    public static float far(boolean snow, float dist, int l, float level) {
        float fade = 1.0F - FAR_FADE * smoothstep(l, EnvZones.FAR_COLUMNS, dist);
        return (snow ? FAR_SNOW : FAR_RAIN) * level * fade;
    }

    /** A far column's top: taller with distance, so the far curtain reads over the ground. */
    public static int farTop(int camBlockY, int l, float dist) {
        return (int) (camBlockY + l + FAR_GROWTH * (dist - l));
    }

    /**
     * The columns to draw around the camera's block (i, k), radius l near: every column of the near square, and out to
     * FAR_COLUMNS (a disc about the camera) the columns of a weather rule and the world's own within WALL_BAND outside a
     * walled weather rule. {@code ruled}: the column has a weather rule. Calls {@code out} with (x, z, near).
     */
    public interface ColumnOut {
        void column(int x, int z, boolean near);
    }

    public static void columns(int i, int k, int l, double camX, double camZ, BiPredicate<Integer, Integer> ruled,
                               BiPredicate<Integer, Integer> nearWall, ColumnOut out) {
        int far = EnvZones.FAR_COLUMNS;
        for (int z = k - far; z <= k + far; z++) {
            for (int x = i - far; x <= i + far; x++) {
                boolean near = Math.abs(x - i) <= l && Math.abs(z - k) <= l;
                if (!near) {
                    double dx = x + 0.5 - camX;
                    double dz = z + 0.5 - camZ;
                    if (dx * dx + dz * dz > far * (double) far) {
                        continue;
                    }
                    if (!ruled.test(x, z) && !nearWall.test(x, z)) {
                        continue;
                    }
                }
                out.column(x, z, near);
            }
        }
    }

    /** The curtain's opacity at height y above its foot, for a flicker value 0..1. */
    public static float curtain(float y, float flicker) {
        if (y < 0.0F || y > CURTAIN_HEIGHT) {
            return 0.0F;
        }
        return CURTAIN_ALPHA * (float) Math.pow(1.0F - y / CURTAIN_HEIGHT, CURTAIN_POWER) * (0.55F + 0.45F * flicker);
    }

    /** The light-map ratio of a scene point to the camera's, per channel, clamped. */
    public static float[] ratio(float[] point, float[] camera) {
        float[] r = new float[3];
        for (int c = 0; c < 3; c++) {
            r[c] = Math.max(RELIGHT_MIN, Math.min(RELIGHT_MAX, point[c] / Math.max(camera[c], 1.0e-3F)));
        }
        return r;
    }

    /**
     * A colour (display values) lit {@code ratio} times as bright: a multiply where it darkens; where it brightens, its
     * luminance follows 1 - (1 - L)^r and the colour is scaled with it (a pack's frame is tone-mapped: no clipping, the
     * hue kept). The realistic pass does the same per pixel (env_pass.fsh scaleLight).
     */
    public static float[] scaleLight(float[] rgb, float[] ratio) {
        float r = 0.2126F * ratio[0] + 0.7152F * ratio[1] + 0.0722F * ratio[2];
        float[] out = new float[3];
        if (r > 1.0F) {
            float lum = Math.max(1.0e-4F, Math.min(1.0F, 0.2126F * rgb[0] + 0.7152F * rgb[1] + 0.0722F * rgb[2]));
            float k = (1.0F - (float) Math.pow(1.0F - lum, r)) / lum;
            for (int c = 0; c < 3; c++) {
                out[c] = Math.max(0.0F, Math.min(1.0F, rgb[c] * k * ratio[c] / Math.max(r, 1.0e-6F)));
            }
        } else {
            for (int c = 0; c < 3; c++) {
                out[c] = Math.max(0.0F, Math.min(1.0F, rgb[c] * ratio[c]));
            }
        }
        return out;
    }

    /** The optical depth of sigma0 e^(-(y - base) / h) along y = yCam + t dy over [t0, t1] (below the base: the base). */
    public static double tauExp(double yCam, double dy, double t0, double t1, double sigma0, double h, double base) {
        double y0 = Math.max(yCam + t0 * dy, base);
        double y1 = Math.max(yCam + t1 * dy, base);
        double e0 = Math.exp(-(y0 - base) / h);
        double e1 = Math.exp(-(y1 - base) / h);
        return Math.abs(dy) < 1.0e-4 ? sigma0 * e0 * (t1 - t0) : sigma0 * h * (e0 - e1) / dy;
    }

    /** How much of a day sky the realm's time rule lays over it: none at midnight. */
    public static float heavenDay(double tod) {
        return Math.min(1.0F, EnvSky.dayFactor(tod) + (EnvSky.sunriseColor(tod) != null ? 0.6F : 0.0F));
    }
}
