package rotp.addons.twoh.client.canonfx.fog;

/** The dark fog's numbers and times (CANON-FX.md 3.5), pure. */
public final class FogShapes {
    public static final int DARK = 0x0B0610;
    public static final int VIOLET = 0x1A0B24;
    public static final int SPARK = 0xB45CFF;
    public static final int SPOT_CORE = 0x9B4DFF;
    public static final int SPOT_RING = 0x5A1FA0;
    public static final float SPOT_CORE_RADIUS = 0.3F;
    public static final float SPOT_RADIUS = 0.45F;
    public static final float[] LAYER_HEIGHT = {0.15F, 0.5F, 0.9F};
    public static final float[] LAYER_SPIN = {0.04F, -0.03F, 0.025F};
    public static final int PUFFS = 18;
    public static final float PUFF_LIFE = 16.0F;
    public static final int SPARKS = 6;
    public static final float SPARK_LIFE = 3.0F;
    public static final int SILENT_TICKS = 3;
    public static final int FADE_TICKS = 10;
    public static final float OUTLINE_TICKS = 6.0F;
    /** Smoke and sparks fade out toward the eye: none within 1 block, all from 2.5 (ADDENDUM-54, the coordinator's ruling). */
    public static final float EYE_NEAR = 1.0F;
    public static final float EYE_FAR = 2.5F;
    public static final float EYE_DROP = 0.02F;
    /**
     * The erosion vapour fades nearer the eye than the fog's smoke: none within 0.6 block, all from 1.5. A player's own
     * vapour rises off his body, all within reach of his eye in first person, so it is gone there; an eroded body at arm's
     * length keeps most of its own (ADDENDUM-54: the player's own erosion shows as the screen's wisps).
     */
    public static final float VAPOUR_EYE_NEAR = 0.6F;
    public static final float VAPOUR_EYE_FAR = 1.5F;

    private FogShapes() {}

    /** A field holds while the server keeps sending it, then fades over 10 ticks after 3 silent ones. */
    public static float fade(long lastSeen, float now) {
        float silent = now - lastSeen - SILENT_TICKS;
        return silent <= 0.0F ? 1.0F : Math.max(0.0F, 1.0F - silent / FADE_TICKS);
    }

    /** The spot pulses bright for 3 ticks in every 10. */
    public static float spotPulse(float t) {
        return ((int) t) % 10 < 3 ? 1.0F : 0.7F;
    }

    /** How much of a puff or spark this far from the eye is drawn (smoothstep from 1 to 2.5 blocks). */
    public static float eyeFade(double distance) {
        double k = (distance - EYE_NEAR) / (EYE_FAR - EYE_NEAR);
        k = k < 0.0 ? 0.0 : Math.min(k, 1.0);
        return (float) (k * k * (3.0 - 2.0 * k));
    }

    /** How much of an erosion vapour square or puff this far from the eye is drawn (smoothstep from 0.6 to 1.5 blocks). */
    public static float vapourEyeFade(double distance) {
        double k = (distance - VAPOUR_EYE_NEAR) / (VAPOUR_EYE_FAR - VAPOUR_EYE_NEAR);
        k = k < 0.0 ? 0.0 : Math.min(k, 1.0);
        return (float) (k * k * (3.0 - 2.0 * k));
    }

    /** Which of the three outlines is shown (they take turns every 6 ticks, so the edge seems to roll). */
    public static int outline(float t) {
        return ((int) (t / OUTLINE_TICKS)) % 3;
    }
}
