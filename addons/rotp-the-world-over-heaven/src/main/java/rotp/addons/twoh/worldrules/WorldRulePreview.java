package rotp.addons.twoh.worldrules;

import java.util.List;
import javax.annotation.Nullable;

import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** Price calculation shared by the world-rule engine and the Truth Page. */
public final class WorldRulePreview {
    private static final OverwriteCost COST = OverwriteCost.DEFAULT;

    private WorldRulePreview() {}

    public record Quote(long openingSouls, double soulsPerSecond) {}

    /** {@code inOwnHeaven}: an area written there ends with the Heaven, as a rule for all of it does. */
    public static Quote quote(WorldRuleDefinition rule, String option, Scope scope, Form form, int radius,
            boolean inOwnHeaven, int dimensions, double realmCostFactor, double costMultiplier) {
        return quote(rule.baseCost(), rule.globalBaseCost(), rule.handler(), option, scope, form, radius, inOwnHeaven,
                dimensions, realmCostFactor, costMultiplier);
    }

    /** Uses the flattened definition and settings synchronized by the server. No scope costs more than a wider one. */
    public static Quote quote(double baseCost, double globalBaseCost, Handler handler, String option, Scope scope,
            Form form, int radius, boolean inOwnHeaven, int dimensions, double realmCostFactor, double costMultiplier) {
        // the share is one of the price he would pay without it, so it is taken of whatever scope sets that price
        boolean shared = hasRealmSwitch(handler, scope, form, inOwnHeaven);
        double realmFactor = shared ? 1 : realmCostFactor;
        double multiplier = shared ? costMultiplier * realmCostFactor : costMultiplier;
        Price price = null;
        for (Scope wider : widerScopes(handler, scope, inOwnHeaven)) {
            var next = price(basePrice(baseCost, globalBaseCost, handler, option, wider), handler, wider, form, radius,
                    dimensions, realmFactor, multiplier);
            price = price == null ? next : new Price(Math.min(price.opening(), next.opening()),
                    Math.min(price.perSecond(), next.perSecond()));
        }
        return new Quote(price.opening(), price.perSecond());
    }

    /**
     * Whether he may choose to pay the full price for a rule on a place in his own Dark Dimension: on any that stands there and
     * is paid once. Both sides.
     *
     * @param inOwnHeaven the writer and the middle of the place are in his own arena
     */
    public static boolean hasRealmSwitch(@Nullable Handler handler, Scope scope, Form form, boolean inOwnHeaven) {
        return inOwnHeaven && handler != null && (scope == Scope.REALM || scope == Scope.AREA) && !oneShot(handler, scope)
                && !billedInRealm(handler, form);
    }

    /**
     * The share of the price for {@link #quote}.
     *
     * @param permanent       his answer that he pays the full price; without a switch it says nothing
     * @param realmCostFactor of the server's settings, 0 to 1
     */
    public static double realmFactor(@Nullable Handler handler, Scope scope, Form form, boolean inOwnHeaven, boolean permanent,
            double realmCostFactor) {
        return permanent && hasRealmSwitch(handler, scope, form, inOwnHeaven) ? 1 : realmCostFactor;
    }

    /** The time that is held in an arena costs souls by the second there. */
    private static boolean billedInRealm(Handler handler, Form form) {
        return form == Form.HELD && (handler == Handler.ENV_TIME || handler == Handler.TIME_HOLD);
    }

    private record Price(long opening, double perSecond) {}

    private static List<Scope> widerScopes(Handler handler, Scope scope, boolean inOwnHeaven) {
        if (oneShot(handler, scope)) return List.of(scope);
        return switch (scope) {
            case AREA -> inOwnHeaven ? List.of(scope, Scope.REALM, Scope.DIMENSION, Scope.UNIVERSE)
                    : List.of(scope, Scope.DIMENSION, Scope.UNIVERSE);
            case DIMENSION -> List.of(scope, Scope.UNIVERSE);
            case REALM, UNIVERSE, SERVER -> List.of(scope);
        };
    }

    private static Price price(double base, Handler handler, Scope scope, Form form, int radius, int dimensions,
            double realmCostFactor, double costMultiplier) {
        if (oneShot(handler, scope)) {
            return new Price(COST.worldRealm(base, 1, costMultiplier).souls(), 0);
        }
        if (scope == Scope.REALM) {
            return new Price(COST.worldRealm(base, realmCostFactor, costMultiplier).souls(),
                    billedInRealm(handler, form) ? COST.worldHeld(base, realmCostFactor, costMultiplier).perSecond() : 0);
        }
        double scopeFactor = switch (scope) {
            case AREA -> COST.areaScopeFactor(radius);
            case DIMENSION -> COST.dimensionScopeFactor();
            case UNIVERSE, SERVER -> COST.universeScopeFactor(dimensions);
            case REALM -> throw new IllegalStateException();
        };
        if (form == Form.INSCRIBED) {
            return new Price(COST.worldInscribed(base, scopeFactor, costMultiplier).souls(), 0);
        }
        var held = COST.worldHeld(base, scopeFactor, costMultiplier);
        return new Price(held.opening().souls(), held.perSecond());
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
