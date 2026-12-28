package rotp.addons.novemberrain.client;

/**
 * Whether November Rain still covers its user, as his client sees it from tick to tick. A change counts once it has
 * held for {@link #HOLD_TICKS} ticks in a row, so a step along the edge of the cover does not chatter, and a Stand
 * that comes back after a while is taken as it is, without a cue.
 */
final class CoverWatch {
    enum Change {
        NONE,
        LOST,
        BACK
    }

    static final int HOLD_TICKS = 4;
    static final int FORGET_TICKS = 20;

    private boolean known;
    private boolean covered;
    private int streak;
    private int lastTick;

    Change observe(boolean coveredNow, int tick) {
        if (!known || tick < lastTick || tick - lastTick > FORGET_TICKS) {
            known = true;
            covered = coveredNow;
            streak = 0;
            lastTick = tick;
            return Change.NONE;
        }
        if (tick == lastTick) {
            return Change.NONE;
        }
        boolean consecutive = tick - lastTick == 1;
        lastTick = tick;
        if (coveredNow == covered) {
            streak = 0;
            return Change.NONE;
        }
        streak = consecutive ? streak + 1 : 1;
        if (streak < HOLD_TICKS) {
            return Change.NONE;
        }
        covered = coveredNow;
        streak = 0;
        return covered ? Change.BACK : Change.LOST;
    }

    boolean covered() {
        return covered;
    }

    void reset() {
        known = false;
        streak = 0;
    }
}
