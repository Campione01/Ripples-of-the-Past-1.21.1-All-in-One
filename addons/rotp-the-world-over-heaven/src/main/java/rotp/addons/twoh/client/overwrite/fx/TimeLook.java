package rotp.addons.twoh.client.overwrite.fx;

/**
 * When a body whose own time runs at another rate shows it (round 38), how it comes in and goes out, and the cold, faint
 * layer over a living body that stands still, which the realistic picture does without. Pure.
 */
public final class TimeLook {
    /** The lasting look's way out and its way in. */
    public static final int END_TICKS = 12;
    public static final int FADE_TICKS = 6;
    /** How far the cold layer whitens the skin at most. */
    public static final float STILL_OVERLAY = 0.16F;
    /** What the cold layer multiplies a still body's vertex colours by (red, green, blue). */
    public static final float[] STILL_TINT = {0.80F, 0.88F, 1.0F};
    /** No look further than this from the camera (blocks). */
    public static final double RANGE = 48;

    private TimeLook() {}

    /** Whether a rate has a lasting look: anything but x1 (a ledger row at x1 changes nothing to see). */
    public static boolean shown(float rate) {
        return rate >= 0F && Math.abs(rate - 1F) > 1e-4F;
    }

    /** How far the lasting look has faded in, {@code age} ticks after the state was applied here. */
    public static float fadeIn(float age) {
        return FxMath.clamp01(age / FADE_TICKS);
    }

    /** What is left of it {@code age} ticks after its end. */
    public static float endAlpha(float age) {
        return age < 0 || age > END_TICKS ? 0F : 1 - FxMath.clamp01(age / END_TICKS);
    }

    /** A still body's vertex colour channel under a cold layer of {@code strength} (0..1). */
    public static float tint(int channel, float strength) {
        return 1 - FxMath.clamp01(strength) * (1 - STILL_TINT[channel]);
    }
}
