package rotp.addons.twoh.client.env;

/**
 * One cell of vanilla's light map (LightTexture.updateLightTexture, 1.21.1) as plain arithmetic: the colour a surface
 * with these sky and block light levels gets under this sky. The screen dark fog lights its smoke with the cell at the
 * player's eye (ADDENDUM-54 section 3), the environment rules compare the cells of two sky states across a zone's wall
 * (ADDENDUM-52 section 3). The dimension's own adjustment (DimensionSpecialEffects.adjustLightmapColors) is the caller's:
 * {@link Inputs#adjust} runs where vanilla runs it.
 */
public final class LightmapCell {
    private LightmapCell() {}

    /** A dimension's adjustment of the colour, in place (vanilla's adjustLightmapColors with its arguments). */
    public interface Adjust {
        void apply(float skyDarken, float flicker, float skyBrightness, int blockLevel, int skyLevel, float[] rgb);
    }

    /**
     * What the light map reads: sky darkening (ClientLevel.getSkyDarken), the lightning flash, the dimension's ambient
     * light, the block light's flicker (0 when unknown: vanilla's is a private random walk around 0), Darkness's gamma
     * loss (its blend factor x darknessEffectScale) and its pulse (calculateDarknessScale x darknessEffectScale), night
     * vision's scale, the dimension's forced bright light map, the boss fog's darkening and the gamma setting.
     */
    public record Inputs(float skyDarken, boolean flash, float ambientLight, float flicker, float darknessGamma,
                         float darknessPulse, float nightVision, boolean forceBright, float darkenWorld, float gamma,
                         Adjust adjust) {
        /** The overworld's light with no effect and the default brightness (50 %): the prototype's case. */
        public static Inputs plain(float skyDarken) {
            return new Inputs(skyDarken, false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, false, 0.0F, 0.5F, null);
        }

        public Inputs withDarkness(float gammaLoss, float pulse) {
            return new Inputs(skyDarken, flash, ambientLight, flicker, gammaLoss, pulse, nightVision, forceBright,
                    darkenWorld, gamma, adjust);
        }
    }

    /** LightTexture.getBrightness: a light level's brightness with the dimension's ambient light. */
    public static float brightness(float ambientLight, int level) {
        return brightness(ambientLight, (float) level);
    }

    /** The same between levels (vanilla's snow columns sit at 3.75 block light: (3 x light + 240) / 4). */
    public static float brightness(float ambientLight, float level) {
        float f = level / 15.0F;
        float f1 = f / (4.0F - 3.0F * f);
        return f1 + (1.0F - f1) * ambientLight;
    }

    /** The cell (sky level, block level) as display values 0..1, written to {@code out} (3 floats) and returned. */
    public static float[] cell(Inputs in, int skyLevel, int blockLevel, float[] out) {
        return cell(in, (float) skyLevel, (float) blockLevel, out);
    }

    /** The same between levels (the dimension's adjustment is told the levels rounded down). */
    public static float[] cell(Inputs in, float skyLevel, float blockLevel, float[] out) {
        float f = in.skyDarken();
        float f1 = in.flash() ? 1.0F : f * 0.95F + 0.05F;
        float sr = f + (1.0F - f) * 0.35F;
        float sb = 1.0F;
        float f7 = in.flicker() + 1.5F;
        float f8 = brightness(in.ambientLight(), skyLevel) * f1;
        float f9 = brightness(in.ambientLight(), blockLevel) * f7;
        float f10 = f9 * ((f9 * 0.6F + 0.4F) * 0.6F + 0.4F);
        float f11 = f9 * (f9 * f9 * 0.6F + 0.4F);
        float r = f9;
        float g = f10;
        float b = f11;
        if (in.forceBright()) {
            r = clamp(r + (0.99F - r) * 0.25F);
            g = clamp(g + (1.12F - g) * 0.25F);
            b = clamp(b + (1.0F - b) * 0.25F);
        } else {
            r += sr * f8;
            g += sr * f8;
            b += sb * f8;
            r += (0.75F - r) * 0.04F;
            g += (0.75F - g) * 0.04F;
            b += (0.75F - b) * 0.04F;
            float dw = in.darkenWorld();
            if (dw > 0.0F) {
                r += (r * 0.7F - r) * dw;
                g += (g * 0.6F - g) * dw;
                b += (b * 0.6F - b) * dw;
            }
        }
        out[0] = r;
        out[1] = g;
        out[2] = b;
        if (in.adjust() != null) {
            in.adjust().apply(f, f7, f8, (int) blockLevel, (int) skyLevel, out);
        }
        r = out[0];
        g = out[1];
        b = out[2];
        float nv = in.nightVision();
        if (nv > 0.0F) {
            float m = Math.max(r, Math.max(g, b));
            if (m < 1.0F) {
                float k = 1.0F / m;
                r += (r * k - r) * nv;
                g += (g * k - g) * nv;
                b += (b * k - b) * nv;
            }
        }
        if (!in.forceBright()) {
            float sub = in.darknessPulse();
            if (sub > 0.0F) {
                r -= sub;
                g -= sub;
                b -= sub;
            }
            r = clamp(r);
            g = clamp(g);
            b = clamp(b);
        }
        float lift = Math.max(0.0F, in.gamma() - in.darknessGamma());
        r += (notGamma(r) - r) * lift;
        g += (notGamma(g) - g) * lift;
        b += (notGamma(b) - b) * lift;
        out[0] = clamp(r + (0.75F - r) * 0.04F);
        out[1] = clamp(g + (0.75F - g) * 0.04F);
        out[2] = clamp(b + (0.75F - b) * 0.04F);
        return out;
    }

    private static float notGamma(float v) {
        float f = 1.0F - v;
        return 1.0F - f * f * f * f;
    }

    private static float clamp(float v) {
        return v < 0.0F ? 0.0F : Math.min(v, 1.0F);
    }
}
