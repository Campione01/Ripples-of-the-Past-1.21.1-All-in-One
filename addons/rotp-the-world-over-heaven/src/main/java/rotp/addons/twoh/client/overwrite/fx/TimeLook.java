package rotp.addons.twoh.client.overwrite.fx;

/**
 * How an individual time speed looks on its body (round 38), apart from the drawing so it can be checked: a faint dial
 * of twelve pips about the waist in the time group's amber, its hand going round as fast as the body's time runs
 * (a turn in four seconds at x1, never shown at x1), cooler and dimmer the slower it runs; "still" stops the hand at
 * twelve, turns the dial pale ice and lays a cold, faint layer over a living body. A write starts with the dial
 * closing in while its hand sweeps one turn; the server's clear ends it with the dial opening out and the cold layer
 * thawing away. Pure.
 */
public final class TimeLook {
    /** The time group's amber (OwCodes.Group.TIME), the slow end's cool grey, and the stillness's pale ice. */
    public static final int AMBER = 0xE2A03A;
    public static final int COOL = 0x9FB4C8;
    public static final int ICE = 0xCFE6FF;
    /** Ticks a turn of the hand takes at x1. */
    public static final float TURN_TICKS = 80F;
    /** The start's and the end's length, and the fade of the lasting look in and out. */
    public static final int START_TICKS = 14;
    public static final int END_TICKS = 12;
    public static final int FADE_TICKS = 6;
    /** The lasting look's strength: the dial, its hand, and the cold layer's overlay at most. */
    public static final float DIAL_ALPHA = 0.22F;
    public static final float HAND_ALPHA = 0.55F;
    public static final float STILL_OVERLAY = 0.16F;
    /** What the cold layer multiplies a still body's vertex colours by (red, green, blue). */
    public static final float[] STILL_TINT = {0.80F, 0.88F, 1.0F};
    /** No look further than this from the camera (blocks), and on no more bodies than this at once. */
    public static final double RANGE = 48;
    public static final int MAX_BODIES = 32;

    private TimeLook() {}

    /** Whether a rate has a lasting look: anything but x1 (a ledger row at x1 changes nothing to see). */
    public static boolean shown(float rate) {
        return rate >= 0F && Math.abs(rate - 1F) > 1e-4F;
    }

    /** The hand's angle in turns at {@code ticks} (game ticks with the partial tick) for a body at {@code rate}. */
    public static float hand(float rate, float ticks) {
        if (rate <= 0F) {
            return 0F;
        }
        float turns = ticks * rate / TURN_TICKS;
        return turns - (float) Math.floor(turns);
    }

    /** The dial's colour: amber when faster, toward cool grey the slower it runs, pale ice when still. */
    public static int colour(float rate) {
        if (rate <= 0F) {
            return ICE;
        }
        if (rate >= 1F) {
            return AMBER;
        }
        float slow = (float) Math.min(1, Math.log(1 / rate) / Math.log(8));
        return mix(AMBER, COOL, slow);
    }

    /** The dial's strength: a little less the slower it runs, the same whatever the speed up. */
    public static float dialAlpha(float rate) {
        return rate > 0F && rate < 1F ? DIAL_ALPHA * 0.8F : DIAL_ALPHA;
    }

    /** How far the lasting look has faded in, {@code age} ticks after the state was applied here. */
    public static float fadeIn(float age) {
        return clamp01(age / FADE_TICKS);
    }

    /** The start: the dial's radius as a share of its own (closing from 1.6), and its strength. */
    public static float startRadius(float age) {
        return 1F + 0.6F * (1 - ease(clamp01(age / START_TICKS)));
    }

    public static float startAlpha(float age) {
        if (age < 0 || age > START_TICKS) {
            return 0F;
        }
        return age < 3 ? age / 3F : 1 - clamp01((age - 3) / (START_TICKS - 3));
    }

    /** The start's hand: one sweep forward for a faster body, back for a slower one, none for a still one. */
    public static float startHand(float rate, float age) {
        float k = ease(clamp01(age / START_TICKS));
        return rate <= 0F ? 0F : rate >= 1F ? k : 1 - k;
    }

    /** The end: the dial opening out to 1.6 of its radius as it fades, and the cold layer thawing over the same. */
    public static float endRadius(float age) {
        return 1F + 0.6F * ease(clamp01(age / END_TICKS));
    }

    public static float endAlpha(float age) {
        return age < 0 || age > END_TICKS ? 0F : 1 - clamp01(age / END_TICKS);
    }

    /** A still body's vertex colour channel under a cold layer of {@code strength} (0..1). */
    public static float tint(int channel, float strength) {
        return 1 - clamp01(strength) * (1 - STILL_TINT[channel]);
    }

    /** The dial's radius about a body {@code width} blocks wide. */
    public static float radius(float width) {
        return Math.max(0.45F, width * 0.75F);
    }

    static float ease(float t) {
        return 1 - (1 - t) * (1 - t);
    }

    static float clamp01(float x) {
        return x < 0 ? 0 : x > 1 ? 1 : x;
    }

    static int mix(int a, int b, float t) {
        float k = clamp01(t);
        int r = Math.round((a >> 16 & 255) * (1 - k) + (b >> 16 & 255) * k);
        int g = Math.round((a >> 8 & 255) * (1 - k) + (b >> 8 & 255) * k);
        int bl = Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return r << 16 | g << 8 | bl;
    }
}
