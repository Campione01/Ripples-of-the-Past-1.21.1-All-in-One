package rotp.addons.twoh.client.overwrite.page;

import java.util.function.IntPredicate;

import rotp.addons.twoh.net.OverwriteWire.RegisteredRow;
import rotp.addons.twoh.net.OverwriteWire.RegistrationState;

/**
 * The marks tab's lists on the R775 page (the backend's revive and erased-mark handoff): how long a Truth Mark has
 * left, and which registered target leads to its death's row for Revive. Pure, so the source contract checks it.
 */
public final class MarkLists {
    /** TwohClientState.markTicksLeft's word for a mark that never runs out. */
    public static final long PERMANENT = Long.MAX_VALUE;

    private MarkLists() {}

    /** Whole seconds left of {@code ticks}, rounded up so a mark shows 0:01 until its last tick. */
    public static long seconds(long ticks) {
        return ticks <= 0 ? 0 : ticks == PERMANENT ? PERMANENT : (ticks + 19) / 20;
    }

    /** Minutes and seconds under an hour ("4:05"), hours, minutes and seconds from an hour on ("2:08:00"). */
    public static String clock(long seconds) {
        long s = Math.max(0, seconds);
        if (s < 3600) {
            return (s / 60) + ":" + two(s % 60);
        }
        return (s / 3600) + ":" + two(s / 60 % 60) + ":" + two(s % 60);
    }

    private static String two(long n) {
        return (n < 10 ? "0" : "") + n;
    }

    /**
     * The death row Revive works on from a registration: only a fallen, revivable one whose death has arrived on the
     * page and is ready ({@code deathReady} tests the row); -1 for every other.
     */
    public static int reviveRow(RegisteredRow registration, IntPredicate deathReady) {
        if (registration.state() != RegistrationState.FALLEN || !registration.revivable()
                || registration.deadRow() < 0) {
            return -1;
        }
        return deathReady.test(registration.deadRow()) ? registration.deadRow() : -1;
    }
}
