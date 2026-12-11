package rotp.addons.twoh.worldrules;

import javax.annotation.Nullable;

import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** Price calculation shared by the world-rule engine and the Truth Page. */
public final class WorldRulePreview {
    private static final OverwriteCost COST = OverwriteCost.DEFAULT;

    private WorldRulePreview() {}

    public record Quote(long openingSouls, double soulsPerSecond, int ritualTicks) {}

    public static Quote quote(WorldRuleDefinition rule, String option, Scope scope, Form form, int radius,
            int dimensions, double realmCostFactor, double costMultiplier) {
        return quote(rule.baseCost(), rule.globalBaseCost(), rule.handler(), option, scope, form, radius, dimensions,
                realmCostFactor, costMultiplier);
    }

    /** Uses the flattened definition and settings synchronized by the server. */
    public static Quote quote(double baseCost, double globalBaseCost, Handler handler, String option, Scope scope,
            Form form, int radius, int dimensions, double realmCostFactor, double costMultiplier) {
        double base = basePrice(baseCost, globalBaseCost, handler, option, scope);
        long opening;
        double perSecond = 0;
        if (oneShot(handler, scope)) {
            opening = COST.worldRealm(base, 1, costMultiplier).souls();
        } else if (scope == Scope.REALM) {
            opening = COST.worldRealm(base, realmCostFactor, costMultiplier).souls();
            if (form == Form.HELD && (handler == Handler.ENV_TIME || handler == Handler.TIME_HOLD)) {
                perSecond = COST.worldHeld(base, realmCostFactor, costMultiplier).perSecond();
            }
        } else {
            double scopeFactor = switch (scope) {
                case AREA -> COST.areaScopeFactor(radius);
                case DIMENSION -> COST.dimensionScopeFactor();
                case UNIVERSE, SERVER -> COST.universeScopeFactor(dimensions);
                case REALM -> throw new IllegalStateException();
            };
            if (form == Form.INSCRIBED) {
                opening = COST.worldInscribed(base, scopeFactor, costMultiplier).souls();
            } else {
                var held = COST.worldHeld(base, scopeFactor, costMultiplier);
                opening = held.opening().souls();
                perSecond = held.perSecond();
            }
        }
        return new Quote(opening, perSecond, COST.worldRequiredTicks(opening, scope == Scope.REALM));
    }

    static boolean oneShot(Handler handler) {
        return handler == Handler.WEATHER_SET || handler == Handler.TIME_SET || handler.adapter();
    }

    static boolean oneShot(Handler handler, Scope scope) {
        return oneShot(handler) && (handler != Handler.TIME_SET || scope != Scope.REALM);
    }

    /**
     * The weather or the time set once on the whole dimension (TW-WR-1): it fixes nothing and holds no slot, so the
     * Saint's Corpse does not gate its scope or form and it does not count against the rules held. The server's
     * progress check and the Truth Page's World tab both ask this, so they cannot disagree.
     */
    public static boolean oneShotChange(@Nullable Handler handler, Scope scope, Form form) {
        return (handler == Handler.WEATHER_SET || handler == Handler.TIME_SET)
                && scope == Scope.DIMENSION && form == Form.INSCRIBED;
    }

    private static double basePrice(double baseCost, double globalBaseCost, Handler handler, String option,
            Scope scope) {
        if (!handler.environment()) return baseCost;
        if (scope == Scope.DIMENSION || scope == Scope.UNIVERSE) return globalBaseCost;
        if (handler == Handler.ENV_GRAVITY) {
            double factor = WorldRuleEnvironment.optionGravity(option);
            if (factor == 0 || factor >= 2) return baseCost * 1.5;
        }
        return baseCost;
    }
}
