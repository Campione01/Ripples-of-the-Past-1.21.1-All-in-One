package rotp.addons.twoh;

import java.util.function.BooleanSupplier;

/**
 * Damage dealt by the /damage command (H1-D33). The aura armor cannot block or reduce it (DESIGN-overwrite-v2 9.6: the
 * void, commands and what the core marks as ignoring defence); the command's own hurt call runs inside {@link #run}.
 */
public final class TwohCommandDamage {
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private TwohCommandDamage() {}

    /** Runs the /damage command's hurt call, marked as command damage for the handlers it reaches. */
    public static boolean run(BooleanSupplier hurt) {
        int[] depth = DEPTH.get();
        depth[0]++;
        try {
            return hurt.getAsBoolean();
        } finally {
            depth[0]--;
        }
    }

    /** The damage being handled now comes from the /damage command. */
    public static boolean during() {
        return DEPTH.get()[0] > 0;
    }
}
