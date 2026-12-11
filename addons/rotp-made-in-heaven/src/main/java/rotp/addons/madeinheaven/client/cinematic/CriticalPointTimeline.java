package rotp.addons.madeinheaven.client.cinematic;

/**
 * What every client shows of the merged climb's critical crossing (ADDENDUM-62 B.3) at a tick of its phase, as pure
 * curves: the white flash of the crossing, the cosmos coming up from under it with the near dust streaming past and
 * slowing, the galaxy turning and drawing nearer, the light that engulfs it all at the end of COSMIC, the white that
 * fills the view in WHITE and holds until the server ends the crossing, and the world coming back from under it.
 * {@code elapsed} is server ticks since the phase began, partial ticks included.
 */
public final class CriticalPointTimeline {
    /** The server's phases (CriticalPointService); the client takes the durations it is sent. */
    public static final int COSMIC_TICKS = 150;
    public static final int WHITE_TICKS = 50;
    /** The crossing's flash: up by FLASH_PEAK_AT, then fading with FLASH_FADE as its time constant. */
    public static final float FLASH_PEAK = 0.95F;
    public static final float FLASH_PEAK_AT = 3.0F;
    public static final float FLASH_FADE = 5.0F;
    /** The cosmos comes up from under the flash over these ticks. */
    public static final float REVEAL_FROM = 1.0F;
    public static final float REVEAL_TICKS = 16.0F;
    /** The near dust: fast at the crossing, slowing to a drift with this time constant. */
    public static final float DRIFT_SPEED = 0.25F;
    public static final float CROSSING_SPEED = 3.0F;
    public static final float SLOWING = 10.0F;
    /** The light that engulfs the cosmos rises over the last ENGULF_TICKS of COSMIC. */
    public static final float ENGULF_TICKS = 45.0F;
    /** The white over the view rises from 0 to ENGULF_WHITE over the last WHITE_RISE_TICKS of COSMIC. */
    public static final float ENGULF_WHITE = 0.6F;
    public static final float WHITE_RISE_TICKS = 30.0F;
    /** How much brighter the view is drawn at the height of the engulfing light: 1 doubles it. */
    public static final float MOST_GAIN = 1.0F;
    /** WHITE: from where COSMIC left the white to whole white in these ticks. */
    public static final float WHITE_RAMP = 6.0F;
    /** A client that comes in partway through COSMIC sees the cosmos come up from white over these ticks. */
    public static final float JOIN_FADE = 8.0F;
    /** Back in the world: the white holds at least this long, at most until the arrival is loaded or RETURN_LONGEST. */
    public static final float RETURN_SHORTEST = 8.0F;
    public static final float RETURN_LONGEST = 40.0F;
    public static final float RETURN_FADE = 24.0F;

    private CriticalPointTimeline() {}

    /** The crossing's white flash in COSMIC, 0 to FLASH_PEAK. */
    public static float flash(float elapsed) {
        if (elapsed <= 0.0F) {
            return 0.0F;
        }
        if (elapsed < FLASH_PEAK_AT) {
            return FLASH_PEAK * smooth(elapsed / FLASH_PEAK_AT);
        }
        float flash = FLASH_PEAK * (float) Math.exp(-(elapsed - FLASH_PEAK_AT) / FLASH_FADE);
        return flash < 0.002F ? 0.0F : flash;
    }

    /** How far the cosmos has come up, 0 to 1. */
    public static float reveal(float elapsed) {
        return smooth((elapsed - REVEAL_FROM) / REVEAL_TICKS);
    }

    /** The near dust's speed, in the shader's units per tick. */
    public static float dustSpeed(float elapsed) {
        return DRIFT_SPEED + CROSSING_SPEED * (float) Math.exp(-Math.max(0.0F, elapsed) / SLOWING);
    }

    /** How far the viewer has travelled towards the galaxy since the crossing: the integral of the dust's speed. */
    public static float travel(float elapsed) {
        float t = Math.max(0.0F, elapsed);
        return DRIFT_SPEED * t + CROSSING_SPEED * SLOWING * (1.0F - (float) Math.exp(-t / SLOWING));
    }

    /** How near the galaxy has drawn, 0 at the crossing to 1 at COSMIC's end. */
    public static float approach(float elapsed, int duration) {
        return clamp(elapsed / Math.max(1, duration));
    }

    /** The light engulfing the cosmos, 0 to 1: through the last ENGULF_TICKS of COSMIC, whole in WHITE. */
    public static float engulf(float elapsed, int duration) {
        return smooth((elapsed - (duration - ENGULF_TICKS)) / ENGULF_TICKS);
    }

    /** The view's brightness gain under the engulfing light, 0 to MOST_GAIN. */
    public static float gain(float engulf) {
        float e = clamp(engulf);
        return MOST_GAIN * e * e;
    }

    /** The white over the view in COSMIC, flash and engulfing light together, 0 to 1. */
    public static float cosmicWhite(float elapsed, int duration) {
        float rise = ENGULF_WHITE * smooth((elapsed - (duration - WHITE_RISE_TICKS)) / WHITE_RISE_TICKS);
        return Math.max(flash(elapsed), rise);
    }

    /** The white over the view in WHITE: from what COSMIC left ({@code from}) to whole white, then held. */
    public static float white(float elapsed, float from) {
        float start = clamp(from);
        return start + (1.0F - start) * smooth(elapsed / WHITE_RAMP);
    }

    /** The white a client that came in partway through COSMIC still has over the cosmos, 1 to 0. */
    public static float joinWhite(float sinceJoin) {
        return 1.0F - smooth(sinceJoin / JOIN_FADE);
    }

    /**
     * How long the white holds after the server ended the crossing: until the arrival is loaded, never shorter than
     * RETURN_SHORTEST nor longer than RETURN_LONGEST. {@code readyAt} is the tick it was first loaded, negative before.
     */
    public static float returnHold(float readyAt) {
        if (readyAt < 0.0F) {
            return RETURN_LONGEST;
        }
        return Math.max(RETURN_SHORTEST, Math.min(RETURN_LONGEST, readyAt));
    }

    /** The white left over the world, {@code since} ticks after the end, from {@code from}, held for {@code hold}. */
    public static float returnWhite(float since, float hold, float from) {
        float start = clamp(from);
        if (since <= hold) {
            return start;
        }
        return start * (1.0F - smooth((since - hold) / RETURN_FADE));
    }

    /** Whether the world has come back whole: the white has gone. */
    public static boolean returned(float since, float hold) {
        return since >= hold + RETURN_FADE;
    }

    public static float smooth(float value) {
        float clamped = clamp(value);
        return clamped * clamped * (3.0F - 2.0F * clamped);
    }

    private static float clamp(float value) {
        return value <= 0.0F ? 0.0F : Math.min(value, 1.0F);
    }
}
