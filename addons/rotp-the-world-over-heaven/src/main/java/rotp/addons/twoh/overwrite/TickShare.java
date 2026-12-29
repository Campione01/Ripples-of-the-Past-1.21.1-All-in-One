package rotp.addons.twoh.overwrite;

import java.util.function.BooleanSupplier;

import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * How long the end of a tick goes on with work that is spread over many ticks. A server that has fallen behind, as after a
 * login, runs tick after tick without a pause to catch up: there the work goes on with an eighth of its share.
 */
public final class TickShare {
    private static final int BEHIND_DIVISOR = 8;

    private TickShare() {}

    /** Asked after each piece of the work: whether this tick has room for another. */
    public static BooleanSupplier of(ServerTickEvent.Post tick, long nanos) {
        long start = System.nanoTime();
        return () -> {
            long spent = System.nanoTime() - start;
            return spent < nanos / BEHIND_DIVISOR || spent < nanos && tick.hasTime();
        };
    }
}
