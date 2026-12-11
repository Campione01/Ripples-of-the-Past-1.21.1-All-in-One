package rotp.addons.twoh.client.env;

/**
 * The vanilla 1.21.1 overworld sky as the client computes it from a time and a weather (ClientLevel.getSkyColor,
 * getSkyDarken, getCloudColor, getStarBrightness; FogRenderer.setupColor; DimensionSpecialEffects.getSunriseColor;
 * DimensionType.timeOfDay), as plain arithmetic so a sky state other than the camera's can be drawn: across a time
 * zone's wall (ADDENDUM-52 section 3), in the realm's veil, in the realistic layers. Colours are display values 0..1.
 * The biome's sky and fog colours are the caller's (vanilla blends them around the camera).
 */
public final class EnvSky {
    private EnvSky() {}

    /** DimensionType.timeOfDay for a fractional day time: 0 at noon (6000), 0.5 at midnight (18000). */
    public static double timeOfDay(double dayTime) {
        double t = dayTime / 24000.0 - 0.25;
        double d0 = t - Math.floor(t);
        double d1 = 0.5 - Math.cos(d0 * Math.PI) / 2.0;
        return (d0 * 2.0 + d1) / 3.0;
    }

    public static float sunAngle(double tod) {
        return (float) (tod * Math.PI * 2.0);
    }

    /** Where the sun is: up at noon, rising in +x. */
    public static float[] sunDir(double tod) {
        float a = sunAngle(tod);
        return new float[] {(float) -Math.sin(a), (float) Math.cos(a), 0.0F};
    }

    /** The sky's daylight factor: cos(angle) x 2 + 0.5, clamped. */
    public static float dayFactor(double tod) {
        return clamp((float) Math.cos(sunAngle(tod)) * 2.0F + 0.5F);
    }

    public static float skyDarken(double tod, float rain, float thunder) {
        float f1 = 1.0F - ((float) Math.cos(sunAngle(tod)) * 2.0F + 0.2F);
        f1 = clamp(f1);
        f1 = 1.0F - f1;
        f1 *= 1.0F - rain * 5.0F / 16.0F;
        f1 *= 1.0F - thunder * 5.0F / 16.0F;
        return f1 * 0.8F + 0.2F;
    }

    private static void greyMix(float[] c, float lum, float amount) {
        float keep = 1.0F - amount;
        float l = (c[0] * 0.3F + c[1] * 0.59F + c[2] * 0.11F) * lum;
        for (int i = 0; i < 3; i++) {
            c[i] = c[i] * keep + l * (1.0F - keep);
        }
    }

    /** ClientLevel.getSkyColor for the biome's sky colour {@code base}; {@code flash}: the lightning flash 0..1. */
    public static float[] skyColor(float[] base, double tod, float rain, float thunder, float flash) {
        float f1 = dayFactor(tod);
        float[] c = {base[0] * f1, base[1] * f1, base[2] * f1};
        if (rain > 0.0F) {
            greyMix(c, 0.6F, rain * 0.75F);
        }
        if (thunder > 0.0F) {
            greyMix(c, 0.2F, thunder * 0.75F);
        }
        if (flash > 0.0F) {
            float f = Math.min(1.0F, flash) * 0.45F;
            c[0] = c[0] * (1.0F - f) + 0.8F * f;
            c[1] = c[1] * (1.0F - f) + 0.8F * f;
            c[2] = c[2] * (1.0F - f) + 1.0F * f;
        }
        return c;
    }

    public static float[] cloudColor(double tod, float rain, float thunder) {
        float f1 = dayFactor(tod);
        float[] c = {1.0F, 1.0F, 1.0F};
        if (rain > 0.0F) {
            greyMix(c, 0.6F, rain * 0.95F);
        }
        c[0] *= f1 * 0.9F + 0.1F;
        c[1] *= f1 * 0.9F + 0.1F;
        c[2] *= f1 * 0.85F + 0.15F;
        if (thunder > 0.0F) {
            greyMix(c, 0.2F, thunder * 0.95F);
        }
        return c;
    }

    public static float starBrightness(double tod) {
        float f1 = clamp(1.0F - ((float) Math.cos(sunAngle(tod)) * 2.0F + 0.25F));
        return f1 * f1 * 0.5F;
    }

    /** DimensionSpecialEffects.getSunriseColor: rgba of the fan toward the sun near sunrise and sunset, or null. */
    public static float[] sunriseColor(double tod) {
        float f1 = (float) Math.cos(sunAngle(tod));
        if (f1 >= -0.4F && f1 <= 0.4F) {
            float f3 = f1 / 0.4F * 0.5F + 0.5F;
            float f4 = 1.0F - (1.0F - (float) Math.sin(f3 * Math.PI)) * 0.99F;
            f4 *= f4;
            return new float[] {f3 * 0.3F + 0.7F, f3 * f3 * 0.7F + 0.2F, 0.2F, f4};
        }
        return null;
    }

    /**
     * FogRenderer.setupColor with no fluid and no effect: the biome's fog colour {@code fogBase} (the overworld's
     * brightness-dependent scale), the sunrise colour toward the sun ({@code lookEast}: the look vector's x), mixed toward
     * the sky by the render distance, then darkened by rain and thunder.
     */
    public static float[] fogColor(float[] fogBase, float[] skyBase, double tod, float rain, float thunder, float lookEast,
                                   float flash, int renderChunks) {
        float f11 = dayFactor(tod);
        float[] fog = {fogBase[0] * (f11 * 0.94F + 0.06F), fogBase[1] * (f11 * 0.94F + 0.06F), fogBase[2] * (f11 * 0.91F + 0.09F)};
        if (renderChunks >= 4) {
            float side = Math.sin(tod * 2.0 * Math.PI) > 0.0 ? -1.0F : 1.0F;
            float f16 = Math.max(0.0F, lookEast * side);
            float[] sr = sunriseColor(tod);
            if (f16 > 0.0F && sr != null) {
                f16 *= sr[3];
                for (int i = 0; i < 3; i++) {
                    fog[i] = fog[i] * (1.0F - f16) + sr[i] * f16;
                }
            }
        }
        float f4 = 1.0F - (float) Math.pow(0.25F + 0.75F * renderChunks / 32.0F, 0.25);
        float[] sky = skyColor(skyBase, tod, rain, thunder, flash);
        for (int i = 0; i < 3; i++) {
            fog[i] = fog[i] + (sky[i] - fog[i]) * f4;
        }
        if (rain > 0.0F) {
            fog[0] *= 1.0F - rain * 0.5F;
            fog[1] *= 1.0F - rain * 0.5F;
            fog[2] *= 1.0F - rain * 0.4F;
        }
        if (thunder > 0.0F) {
            for (int i = 0; i < 3; i++) {
                fog[i] *= 1.0F - thunder * 0.5F;
            }
        }
        return fog;
    }

    /** A packed 0xRRGGBB colour as three 0..1 floats. */
    public static float[] rgb(int c) {
        return new float[] {((c >> 16) & 255) / 255.0F, ((c >> 8) & 255) / 255.0F, (c & 255) / 255.0F};
    }

    static float clamp(float v) {
        return v < 0.0F ? 0.0F : Math.min(v, 1.0F);
    }
}
