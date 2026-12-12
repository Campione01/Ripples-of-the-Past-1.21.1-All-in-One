package rotp.addons.scarymonsters.client;

/** The Scary HUD's timing, apart from drawing so it can be checked without a game. */
public final class ScaryHudRules {
    /**
     * 1.16 faded the dragon vignette in over 160 rendered frames, about 2.7 s at 60 frames a second; here it takes the
     * same 2.7 s of game time at any frame rate.
     */
    public static final int FADE_IN_TICKS = 54;

    /** What the cyan bar over the experience bar shows; one at a time. */
    public enum Bar { NONE, CHANNEL, FLIGHT, ARMED }

    private ScaryHudRules() {}

    /**
     * A channel first, then a ridden flyer's flight, then the time left of the owner's armed virus (its melee hits
     * spread the virus while the bar drains).
     */
    public static Bar bar(boolean channeling, boolean riddenFlyer, float armedLeft) {
        if (channeling) return Bar.CHANNEL;
        if (riddenFlyer) return Bar.FLIGHT;
        return armedLeft > 0.0F ? Bar.ARMED : Bar.NONE;
    }

    public static float vignetteAlpha(long elapsedTicks, float partialTick) {
        float shown = (Math.max(0L, elapsedTicks) + partialTick) / FADE_IN_TICKS;
        return Math.max(0.0F, Math.min(1.0F, shown));
    }
}
