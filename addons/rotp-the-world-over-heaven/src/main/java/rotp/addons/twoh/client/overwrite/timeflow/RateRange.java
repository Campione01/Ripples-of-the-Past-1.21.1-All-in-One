package rotp.addons.twoh.client.overwrite.timeflow;

import rotp.addons.twoh.timeflow.TimeFlowSpec;

/**
 * The rates the time-flow editor offers inside the server's last limits: x0 ("still") only where the server lets him
 * write and says its lowest rate is 0, otherwise nothing under the first moving rate. Pure; TimeFlowDraft asks it.
 */
public final class RateRange {
    private RateRange() {}

    public static boolean offersStill(boolean available, float minimum) {
        return available && minimum == 0F;
    }

    /** The lowest rate the fine step reaches. */
    public static float lowest(boolean available, float minimum) {
        return offersStill(available, minimum) ? 0F : Math.max(TimeFlowSpec.FIRST_MOVING_RATE, minimum);
    }

    public static float clamp(boolean available, float minimum, float maximum, float value) {
        float lo = lowest(available, minimum);
        return Math.max(lo, Math.min(Math.max(lo, maximum), value));
    }

    public static boolean offers(boolean available, float minimum, float maximum, float rate) {
        return rate >= lowest(available, minimum) && rate <= maximum;
    }
}
