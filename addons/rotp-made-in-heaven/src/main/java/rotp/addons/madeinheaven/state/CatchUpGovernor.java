package rotp.addons.madeinheaven.state;

/**
 * Keeps a long catch-up from stalling the server (DECISIONS round 4): once per window of the server's own average,
 * a tick time above the budget halves the multiplier of random ticks, block entities and non-living entities, down to
 * {@link #FLOOR}; below {@link #RESTORE_SHARE} of the budget it gives one halving back. The date is never governed.
 * Plain arithmetic, so the contract runs it.
 */
public final class CatchUpGovernor {
    public static final int FLOOR = 2;
    /** MinecraftServer averages its last 100 tick times: one sample per 5 s. */
    public static final int WINDOW_TICKS = 100;
    public static final double RESTORE_SHARE = 0.75D;
    private static final int MAX_HALVINGS = 8;

    private int halvings;

    public int halvings() {
        return halvings;
    }

    public void reset() {
        halvings = 0;
    }

    /** The multiplier the governed channels get now. */
    public int govern(int multiplier) {
        return govern(multiplier, halvings);
    }

    public static int govern(int multiplier, int halvings) {
        if (multiplier <= FLOOR || halvings <= 0) {
            return multiplier;
        }
        return Math.max(FLOOR, multiplier >> Math.min(halvings, MAX_HALVINGS));
    }

    /** One window's verdict on the server's average tick time, at the multiplier the curve asks for now. */
    public void sample(double averageMillis, double budgetMillis, int multiplier) {
        if (averageMillis > budgetMillis) {
            if (govern(multiplier) > FLOOR && halvings < MAX_HALVINGS) {
                halvings++;
            }
        }
        else if (averageMillis < budgetMillis * RESTORE_SHARE && halvings > 0) {
            halvings--;
        }
    }
}
