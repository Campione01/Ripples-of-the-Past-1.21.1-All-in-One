package rotp.addons.twoh.overwrite.race;

/**
 * A Stand's resolve gauge decays by itself while it is held, so a price the player confirmed for writing it was made
 * from a reading the gauge leaves a little each tick (UF4-DS-D01: the write came back as a changed quote whenever the
 * gauge was not empty, and nobody was told). The confirmed price stands for what decay alone took off the gauge: it may
 * only have gone down, by no more than the core's decay takes in the time between, and within a window. The time that
 * counts is the charge's own time and a grace of five seconds at most: a price confirmed at a high gauge is not kept
 * for the half a minute the window gives while the gauge decays to a low one and then paid as the dearer write it has
 * become. A holder whose own clock runs faster than the server's (an individual time above x1) takes the core's decay
 * once for each tick it runs, so the time between counts at the faster of the two clocks the readings saw, a part of a
 * tick as a tick; a clock that runs slow takes off no less than the server's does. Anything else, a gain, a spend,
 * another level or another price, is a changed quote as before.
 */
public final class ResolveDecay {
    /** The core's ResolveCounter.RESOLVE_DECAY (protected there): units of the gauge a holder loses each tick. */
    static final double UNITS_PER_TICK = 2;
    /** How long a confirmed price may be used while the gauge decays: thirty seconds. */
    static final long WINDOW_TICKS = 600;
    /** What a confirmed price may be held past its charge before the decay stops counting for it: five seconds. */
    static final long GRACE_TICKS = 100;
    /** Float noise of a percent read from a gauge, a small part of what one tick takes off the largest bar. */
    private static final double SLACK_PERCENT = 1e-4;

    /**
     * The gauge at a game time: its percent of the bar, the bar's size in units (it changes with the level) and the
     * rate its holder's own clock runs at, 1 for the server's.
     */
    public record Reading(long gameTime, double percent, float span, double rate) {
        public Reading(long gameTime, double percent, float span) {
            this(gameTime, percent, span, 1);
        }
    }

    private ResolveDecay() {}

    /**
     * Whether the gauge has changed from the confirmed reading by decay alone, in the time the charge takes
     * ({@code chargeTicks}) and the grace: what decays past those is not taken off the price.
     */
    static boolean decayedOnly(Reading confirmed, Reading now, int chargeTicks) {
        long ticks = now.gameTime() - confirmed.gameTime();
        if (ticks < 0 || ticks > WINDOW_TICKS || !(confirmed.span() > 0) || now.span() != confirmed.span()) {
            return false;
        }
        long counted = Math.min(ticks, chargeTicks + GRACE_TICKS);
        // Above x4.17 the drain of a level-0 Resolve effect (bar/300 a tick) fits in the decay allowed and may pass as decay; the time bounds it.
        double steps = Math.ceil(Math.max(1, Math.max(confirmed.rate(), now.rate())) * counted);
        double lost = confirmed.percent() - now.percent();
        return lost >= -SLACK_PERCENT && lost <= 100 * UNITS_PER_TICK * steps / confirmed.span() + SLACK_PERCENT;
    }
}
