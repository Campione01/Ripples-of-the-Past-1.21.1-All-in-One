package rotp.addons.twoh.selfoverwrite;

/**
 * One user's act: which, how it is shown, with which hand, and when it began. The driver of the whole picture:
 * {@link #at} answers for any game time, so whoever joins later sees the act where it is.
 *
 * @param rightHand     the hand that is laid on the chest (the free one; the off hand when both are full)
 * @param startGameTime the server's game time of the act's first tick
 * @param breakGameTime when it was broken off, {@link #RUNS} while it was not
 */
public record SelfOverwriteRun(SelfOverwriteAct act, SelfOverwriteKind kind, boolean rightHand, long startGameTime,
                               long breakGameTime) {
    public static final long RUNS = Long.MAX_VALUE;

    public SelfOverwriteRun(SelfOverwriteAct act, SelfOverwriteKind kind, boolean rightHand, long startGameTime) {
        this(act, kind, rightHand, startGameTime, RUNS);
    }

    /** The hand for the chest: the main hand when it is empty, else the off hand. */
    public static boolean usesRightHand(boolean rightHanded, boolean mainHandEmpty) {
        return rightHanded == mainHandEmpty;
    }

    public boolean brokenOff() {
        return breakGameTime != RUNS;
    }

    /** The game time of the write. */
    public long writeGameTime() {
        return startGameTime + act.chargeTicks();
    }

    /** Ticks since the charge ended, by the write or broken off, whichever came first; negative while it lasts. */
    public float sinceChargeEnd(long gameTime, float partialTick) {
        return gameTime - Math.min(breakGameTime, writeGameTime()) + partialTick;
    }

    /** 0 to 1: how far the charge is, as its light on the hand shows it, 1 at the write; or was when it ended. */
    public float charged(long gameTime, float partialTick) {
        float ends = Math.min(breakGameTime, writeGameTime()) - startGameTime;
        return SelfOverwriteMoment.lightAt(act, Math.min(gameTime - startGameTime + partialTick, ends));
    }

    /**
     * The act ends at {@code gameTime} without a write: hand, Stand and light let go. A write may be refused as late as in
     * its own tick, and the word of it come after that: what already shows of the write goes out then. For an act that was
     * broken off already nothing changes and the same run comes back.
     */
    public SelfOverwriteRun breakOff(long gameTime) {
        if (brokenOff()) {
            return this;
        }
        return new SelfOverwriteRun(act, kind, rightHand, startGameTime, Math.max(gameTime, startGameTime));
    }

    public SelfOverwriteMoment at(long gameTime, float partialTick) {
        // only the difference fits a float: a game time itself would be rounded by many ticks in an old world
        float ticks = gameTime - startGameTime + partialTick;
        if (brokenOff() && ticks >= breakGameTime - startGameTime) {
            return SelfOverwriteMoment.brokenOff(act, kind, ticks, breakGameTime - startGameTime);
        }
        return SelfOverwriteMoment.running(act, kind, ticks);
    }
}
