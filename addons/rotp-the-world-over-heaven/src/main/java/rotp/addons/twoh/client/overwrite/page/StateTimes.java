package rotp.addons.twoh.client.overwrite.page;

import java.util.Map;

import net.minecraft.resources.ResourceLocation;

/**
 * How long a written state lasts (main's R9): a record's end is a server game time (StateRow.expiresGameTime, 0 for
 * none); an operation's own duration is what its limits give now (seal_all's max_ticks unless permanent,
 * seal_ability's duration_seconds). A state with an end never reads "no time limit".
 */
public final class StateTimes {
    private StateTimes() {}

    /** Whole seconds left of a record that ends at {@code expiresAt}, rounded up; -1 when it has no end. */
    public static int secondsLeft(long expiresAt, long gameTime) {
        if (expiresAt <= 0) {
            return -1;
        }
        return (int) Math.max(0, (expiresAt - gameTime + 19) / 20);
    }

    /** The operation's fixed duration in seconds by its current limits; -1 when its states have no fixed end. */
    public static int opSeconds(ResourceLocation op, Map<String, Double> limits) {
        if (!"rotp_twoh".equals(op.getNamespace())) {
            return -1;
        }
        return switch (op.getPath()) {
            case "seal_all" -> limits.getOrDefault("permanent", 0.0) > 0 ? -1
                    : positive(limits.getOrDefault("max_ticks", 0.0) / 20);
            case "seal_ability" -> positive(limits.getOrDefault("duration_seconds", 0.0));
            default -> -1;
        };
    }

    private static int positive(double seconds) {
        return seconds > 0 ? (int) Math.ceil(seconds) : -1;
    }
}
