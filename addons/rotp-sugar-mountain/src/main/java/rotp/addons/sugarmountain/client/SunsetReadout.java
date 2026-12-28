package rotp.addons.sugarmountain.client;

/** When the number of unspent rewards shows. Pure. */
public final class SunsetReadout {
    /** The last minute before the deadline. */
    public static final long URGENT_TICKS = 1200;

    private SunsetReadout() {}

    /** Rewards are left in the last minute. {@code ticksLeft} is SpringView's, -1 without a deadline. */
    public static boolean shown(long ticksLeft, int rewards) {
        return rewards > 0 && ticksLeft >= 0 && ticksLeft < URGENT_TICKS;
    }
}
