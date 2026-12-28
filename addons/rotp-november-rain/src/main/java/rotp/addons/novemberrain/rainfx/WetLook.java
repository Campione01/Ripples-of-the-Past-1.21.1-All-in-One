package rotp.addons.novemberrain.rainfx;

/**
 * The wet look November Rain gives the ground inside its zone under a pack that hides rain: the curve a rain-aware pack
 * (iterationRP's terrain code, its default porosity) puts on wet surfaces, so the zone looks as the pack's own rain
 * would. The shader's wet_look.glsl holds the same constants (the contract keeps them equal). Pure.
 */
public final class WetLook {
    /** Darkening at full wet: sqrt(porosity 0.2) x porosity absorption 0.4. */
    public static final float DARKEN = 0.179F;
    /** Extra saturation at full wet, before calibration against the pack's real rain. */
    public static final float SAT_WET = 0.10F;
    /** How much of the reflection a fully wet surface takes (the pack's mirror smoothness at full wet). */
    public static final float GLOSS = 1.0F;
    /** The pack's wetness half-life: the zone's wetness builds and dries as fast. */
    public static final float HALF_LIFE_S = 1.0F;

    private WetLook() {}

    /** How wet a surface looks: the porosity curve, then less on sides and none underneath, then the patches. */
    public static float wet(float zoneWet, float nUp, float patch) {
        float porous = saturate(1.6F * zoneWet - 0.04F);
        return porous * saturate(nUp * 0.5F + 0.5F) * patch;
    }

    /** The patch factor from the value noise sum n: 1 where it is low, down to 0.3. */
    public static float patch(float n) {
        return saturate(1.0F - n * 0.25F) * 0.7F + 0.3F;
    }

    /** The albedo factor at a wetness. */
    public static float darken(float wet) {
        return 1.0F - DARKEN * wet;
    }

    /** One step of easing toward a target with the half-life, never past it. */
    public static float ease(float current, float target, float seconds) {
        float step = 1.0F - (float) Math.pow(2.0D, -seconds / HALF_LIFE_S);
        return current + (target - current) * step;
    }

    /** The zone's own wetness under real rain: the pack's own wetness takes over, so the two never add up. */
    public static float fadeForRealRain(float local, float realWet) {
        return local * (1.0F - saturate(realWet));
    }

    private static float saturate(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }
}
