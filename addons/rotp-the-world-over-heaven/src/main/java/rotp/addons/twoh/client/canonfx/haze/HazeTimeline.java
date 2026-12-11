package rotp.addons.twoh.client.canonfx.haze;

/**
 * The Haze film's strength (CANON-FX.md 3.4), pure: 0.45 times the accessibility setting, rising over the first 6 ticks
 * and falling over the last 10 of the effect. A renewed effect keeps the film up: its age is not reset.
 */
public final class HazeTimeline {
    public static final float PEAK = 0.45F;
    public static final float RISE_TICKS = 6.0F;
    public static final float FALL_TICKS = 10.0F;
    /** Shares of the peak: the even layer, each of the two drifting cloud layers, the thicker rim. */
    public static final float BASE = 0.75F;
    public static final float CLOUD = 0.125F;
    public static final float RIM = 0.4F;

    private HazeTimeline() {}

    public static float alpha(float age, float remaining, float strength) {
        if (remaining <= 0.0F || age < 0.0F) {
            return 0.0F;
        }
        float up = Math.min(1.0F, age / RISE_TICKS);
        float down = Math.min(1.0F, remaining / FALL_TICKS);
        return PEAK * strength * Math.min(up, down);
    }

    /** The most the film ever covers, at a corner where both clouds peak: never a full blind. */
    public static float maxCover(float strength) {
        return PEAK * strength * (BASE + 2 * CLOUD + RIM);
    }
}
