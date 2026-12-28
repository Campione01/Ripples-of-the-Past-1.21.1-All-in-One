package rotp.addons.twoh.client.overwrite.page;

import java.util.Map;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.overwrite.IndividualTime;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;

/**
 * How long a written state lasts (main's R9): a record's end is a server game time (StateRow.expiresGameTime, 0 for
 * none); the longest an operation can be set to last is what its limits give now, as the server reads them
 * (LivingOverwriteHandlers.durationTicks, StandOverwrites.sealTicks).
 */
public final class StateTimes {
    private StateTimes() {}

    /** A legal rate on anyone else always has a deadline, including a rate of zero. */
    static boolean ends(ResourceLocation op, TargetKind target, int hold, int longest) {
        if (IndividualTime.is(op)) return target != TargetKind.SELF;
        return hold > 0 || longest > 0 || "rotp_twoh".equals(op.getNamespace())
                && (op.getPath().equals("corpse_visibility") || op.getPath().equals("corpse_passive_suppression"));
    }

    /** Whole seconds left of a record that ends at {@code expiresAt}, rounded up; -1 when it has no end. */
    public static int secondsLeft(long expiresAt, long gameTime) {
        if (expiresAt <= 0) {
            return -1;
        }
        return (int) Math.max(0, (expiresAt - gameTime + 19) / 20);
    }

    /**
     * The longest that a state can be set to last, in whole seconds by the limits now; -1 when it can last until it is
     * restored. {@code option}: what is forbidden, "" for an operation without a choice; {@code player}: on a player.
     */
    public static int longestSeconds(ResourceLocation op, String option, boolean player, Map<String, Double> limits) {
        double seconds = !"rotp_twoh".equals(op.getNamespace()) ? 0 : switch (op.getPath()) {
            case "seal_all" -> limits.getOrDefault("permanent", 0.0) > 0 ? 0 : limits.getOrDefault("max_ticks", 0.0) / 20;
            case "seal_ability" -> limits.getOrDefault("duration_seconds", 0.0);
            case "will_forbid" -> option.equals("stand") ? limits.getOrDefault("stand_duration_seconds", 0.0)
                    : player ? limits.getOrDefault("player_duration_seconds", 0.0) : 0;
            case "will_pacify" -> player ? limits.getOrDefault("player_duration_seconds", 0.0) : 0;
            default -> 0;
        };
        return seconds > 0 ? (int) Math.ceil(seconds) : -1;
    }
}
