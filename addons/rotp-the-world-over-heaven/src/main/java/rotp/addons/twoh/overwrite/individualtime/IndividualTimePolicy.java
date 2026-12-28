package rotp.addons.twoh.overwrite.individualtime;

import java.util.Objects;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

public final class IndividualTimePolicy {
    public static final ResourceLocation ID = TheWorldOverHeavenAddon.id("individual_time");
    public static final double RATE_STEP = 0.125;
    public static final double MAX_RATE = 8;
    private static final double LOG_TWO = Math.log(2);
    private static final double OBJECT_FREEZE_UNITS = 4;
    /** What the clock of a thing costs of the clock of a being. */
    private static final double OBJECT_SHARE = 0.25;

    private IndividualTimePolicy() {}

    public enum Target { SELF, PLAYER, ENTITY }

    public record Params(Target target, double rate) {
        public Params {
            Objects.requireNonNull(target);
        }
    }

    public record Limits(double minRate, double maxRate, long entityDurationTicks, long playerDurationTicks,
            long entityFreezeDurationTicks, long playerFreezeDurationTicks) {}

    public static Limits limits(ServerPlayer author) {
        return readLimits(TwohCorpseLimits.limitsFor(author, ID));
    }

    static Limits readLimits(TwohCorpseLimits.Limits configured) {
        return new Limits(configured.number("rate_min", 0.5), configured.number("rate_max", 2),
                Math.round(20 * configured.number("entity_duration_seconds", 60)),
                Math.round(20 * configured.number("player_duration_seconds", 30)),
                Math.round(20 * configured.number("entity_freeze_seconds", 0)),
                Math.round(20 * configured.number("player_freeze_seconds", 0)));
    }

    public static boolean permits(Limits limits, Params params) {
        double rate = params.rate();
        if (!validRate(rate)) {
            return false;
        }
        if (rate == 0) {
            return ticks(limits, params) > 0;
        }
        return rate >= limits.minRate() && rate <= limits.maxRate()
                && (params.target() == Target.SELF || ticks(limits, params) > 0);
    }

    public static long durationTicks(Limits limits, Params params) {
        if (!permits(limits, params)) {
            throw new IllegalArgumentException("Individual time rate is unavailable for this target");
        }
        return ticks(limits, params);
    }

    private static long ticks(Limits limits, Params params) {
        return switch (params.target()) {
            case SELF -> 0;
            case PLAYER -> params.rate() == 0 ? limits.playerFreezeDurationTicks() : limits.playerDurationTicks();
            case ENTITY -> params.rate() == 0 ? limits.entityFreezeDurationTicks() : limits.entityDurationTicks();
        };
    }

    public static boolean validRate(double rate) {
        double steps = rate / RATE_STEP;
        return rate >= 0 && rate <= MAX_RATE && steps == Math.rint(steps);
    }

    /** The share of its time taken from a being; given time counts twice, since a being moves and strikes faster with it. */
    public static double units(double rate) {
        requireRate(rate);
        return rate < 1 ? 1 - rate : 2 * (rate - 1);
    }

    public static long price(OverwriteCost cost, double baseCost, double rate, double targetFactor,
            double realmFactor, double costMultiplier) {
        double units = units(rate);
        return units == 0 ? 0 : cost.price(baseCost, units, targetFactor, 1, false, realmFactor, costMultiplier).souls();
    }

    /** A thing gains no second strength from its clock: every doubling or halving costs the same. */
    public static long objectPrice(OverwriteCost cost, double baseCost, double rate, double realmFactor, double costMultiplier) {
        requireRate(rate);
        double units = rate == 0 ? OBJECT_FREEZE_UNITS : Math.abs(Math.log(rate) / LOG_TWO);
        return units == 0 ? 0 : cost.price(baseCost * OBJECT_SHARE, units, 1, 1, false, realmFactor, costMultiplier).souls();
    }

    private static void requireRate(double rate) {
        if (!validRate(rate)) {
            throw new IllegalArgumentException("Invalid individual time rate: " + rate);
        }
    }
}
