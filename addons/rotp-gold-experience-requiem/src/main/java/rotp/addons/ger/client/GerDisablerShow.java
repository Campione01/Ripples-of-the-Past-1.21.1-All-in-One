package rotp.addons.ger.client;

/**
 * How the Disabler's ball looks at a moment, in seconds since it began: a golden ring alone, the ring turning into a black
 * shell on its way outwards, the shell fading as a whole, colour back at one stroke with a short rest of gold.
 * Lengths are shares of the Stand's height. disabler_collapse.fsh draws what this says.
 */
public final class GerDisablerShow {
    public static final float SECONDS_PER_TICK = 1.0F / 20.0F;
    /** Until then there is nothing black and no colour is lost. */
    public static final float GOLD_ALONE_SECONDS = 0.05F;
    public static final float OPEN_SECONDS = 0.15F;
    public static final float COLOUR_BACK_SECONDS = 0.60F;
    public static final float END_SECONDS = 0.65F;

    private static final float FIRST_RADIUS = 0.40F;
    private static final float GOLDEN_RADIUS = 0.48F;
    private static final float FULL_RADIUS = 1.25F;
    /** The ring's own speed as it turns black, as a share of the way still before it: it goes on without a jerk. */
    private static final float KEPT_SPEED = (GOLDEN_RADIUS - FIRST_RADIUS) / GOLD_ALONE_SECONDS
            * (OPEN_SECONDS - GOLD_ALONE_SECONDS) / (FULL_RADIUS - GOLDEN_RADIUS);
    private static final float LEFT_AT_THE_END = 0.5F;

    private GerDisablerShow() {}

    public static float radius(float seconds) {
        if (seconds < GOLD_ALONE_SECONDS) {
            return FIRST_RADIUS + (GOLDEN_RADIUS - FIRST_RADIUS) * Math.max(seconds, 0.0F) / GOLD_ALONE_SECONDS;
        }
        float way = Math.min((seconds - GOLD_ALONE_SECONDS) / (OPEN_SECONDS - GOLD_ALONE_SECONDS), 1.0F);
        float gone = way * way * (3.0F - 2.0F * way) + KEPT_SPEED * way * (1.0F - way) * (1.0F - way);
        return GOLDEN_RADIUS + (FULL_RADIUS - GOLDEN_RADIUS) * gone;
    }

    /** Of all that is black, and of the colour that is lost. */
    public static float dark(float seconds) {
        return seconds >= COLOUR_BACK_SECONDS ? 0.0F : smooth(GOLD_ALONE_SECONDS, 0.11F, seconds)
                * (1.0F - (1.0F - LEFT_AT_THE_END) * smooth(0.30F, COLOUR_BACK_SECONDS, seconds));
    }

    public static float gold(float seconds) {
        return smooth(0.0F, 0.012F, seconds) * (1.0F - smooth(0.07F, OPEN_SECONDS, seconds));
    }

    /** How far the ring's glow reaches outwards. */
    public static float goldWidth(float seconds) {
        return 0.03F + 0.17F * Math.max(1.0F - seconds / OPEN_SECONDS, 0.0F);
    }

    /** The gold left round user and Stand once colour is back. */
    public static float rest(float seconds) {
        return smooth(COLOUR_BACK_SECONDS - 0.005F, COLOUR_BACK_SECONDS + 0.005F, seconds)
                * (1.0F - smooth(COLOUR_BACK_SECONDS + 0.01F, END_SECONDS, seconds));
    }

    private static float smooth(float from, float to, float at) {
        float share = Math.clamp((at - from) / (to - from), 0.0F, 1.0F);
        return share * share * (3.0F - 2.0F * share);
    }
}
