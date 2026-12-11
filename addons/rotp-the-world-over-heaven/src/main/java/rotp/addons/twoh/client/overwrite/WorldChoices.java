package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.WorldModel.Form;
import rotp.addons.twoh.client.overwrite.WorldModel.Order;
import rotp.addons.twoh.client.overwrite.WorldModel.RuleDef;
import rotp.addons.twoh.client.overwrite.WorldModel.Scope;
import rotp.addons.twoh.client.overwrite.WorldModel.View;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowText;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;

import net.minecraft.network.chat.Component;

/**
 * What the World tab lets the user write now (frontend brief 5.5; ADDENDUM-52; PROPOSAL-50 v2 2.9): the choices of a
 * rule (its options, scopes and forms) and why one is locked. The Saint's Corpse speaks first, naming the part that
 * lifts it (the rules of the world_rule limits: radius, inscribing, the whole dimension, sanctuary and keep inventory,
 * the sky fixed for good, the gravity factors, how many at once); then the server's own word on that rule, scope and
 * form. A rule without corpse data is limited by nothing here. Pure.
 */
public final class WorldChoices {
    /** The world rules' entry in the corpse limits (the corpse-limits lane's corpse_limits/world_rules.json). */
    public static final String LIMITS = "world_rule";

    private static final char EN_DASH = (char) 0x2013;

    /** A rule that needs a corpse value of its own: sanctuary, keep inventory, the sky fixed for good. */
    static final Map<String, String> RULE_FLAGS = Map.of("sanctuary", "sanctuary", "keep_inventory", "keep_inventory",
            "weather_hold", "lock_weather");

    /**
     * A rule whose corpse value counts outside his own Heaven only (G6-D15): holding the time there is the Heaven's
     * own business, anywhere else it fixes the time of other players' sky.
     */
    static final Map<String, String> OUTSIDE_REALM_FLAGS = Map.of("time_hold", "lock_time");

    /** An environment rule written on a whole dimension for good fixes its sky or its gravity (ADDENDUM-52 1). */
    static final Map<String, String> FIXED = Map.of("environment_weather", "lock_weather", "environment_time",
            "lock_time", "environment_gravity", "lock_gravity");

    /** The gravity rule's options as factors (the world-rules lane's ids). */
    static final Map<String, Double> GRAVITY = Map.of("zero", 0.0, "low", 0.5, "heavy_1_5", 1.5, "heavy_2", 2.0,
            "heavy_3", 3.0, "heavy_4", 4.0);

    /** One scope choice: a radius, or a scope of its own. */
    public record ScopeChoice(Scope scope, int radius) {
        public Component label() {
            return switch (scope) {
                case RADIUS -> Component.literal(Integer.toString(radius));
                case REALM -> Component.translatable("gui.rotp_twoh.world.scope.realm");
                case DIMENSION -> Component.translatable("gui.rotp_twoh.world.scope.dimension");
                case UNIVERSE -> Component.translatable("gui.rotp_twoh.world.scope.universe");
            };
        }

        public Component label(int dimensionCount) {
            Component title = label();
            if (scope != Scope.UNIVERSE) {
                return title;
            }
            // Show the price multiplier relative to one dimension.
            OverwriteCost cost = OverwriteCost.DEFAULT;
            float multiplier = (float) (cost.universeScopeFactor(dimensionCount) / cost.dimensionScopeFactor());
            return title.copy().append(" " + TimeFlowText.rate(multiplier));
        }

        public boolean is(Order order) {
            return order.scope() == scope && (scope != Scope.RADIUS || order.radius() == radius);
        }
    }

    private WorldChoices() {}

    /** The scopes a rule offers here: the four radii, the user's own Heaven while he is in it, the dimension, all. */
    public static List<ScopeChoice> scopes(RuleDef def, boolean insideOwnRealm) {
        List<ScopeChoice> out = new ArrayList<>();
        if (def.scopes().contains(Scope.RADIUS)) {
            for (int r : WorldModel.RADII) {
                out.add(new ScopeChoice(Scope.RADIUS, r));
            }
        }
        if (insideOwnRealm && def.scopes().contains(Scope.REALM)) {
            out.add(new ScopeChoice(Scope.REALM, 0));
        }
        if (def.scopes().contains(Scope.DIMENSION)) {
            out.add(new ScopeChoice(Scope.DIMENSION, 0));
        }
        if (def.scopes().contains(Scope.UNIVERSE)) {
            out.add(new ScopeChoice(Scope.UNIVERSE, 0));
        }
        return out;
    }

    /**
     * A first order for a rule: its first option, or for a typed number the rule's present value; inside his own Heaven
     * that Heaven, else the smallest radius or the first scope; held when the rule may be held.
     */
    @Nullable
    public static Order first(RuleDef def, boolean insideOwnRealm) {
        return first(def, insideOwnRealm, WorldModel.view());
    }

    @Nullable
    public static Order first(RuleDef def, boolean insideOwnRealm, View view) {
        List<ScopeChoice> scopes = scopes(def, insideOwnRealm);
        if (scopes.isEmpty() || def.forms().isEmpty()) {
            return null;
        }
        ScopeChoice scope = scopes.stream().filter(s -> s.scope() == Scope.REALM).findFirst().orElse(scopes.get(0));
        Form form = def.forms().contains(Form.HELD) ? Form.HELD : def.forms().get(0);
        // a rule without options, and a typed number, take -1 alone on the wire (TwohWorldRuleOrder.fromWire)
        Integer number = def.integer() ? Integer.valueOf(def.initialInteger(view.currentValue(def.index()))) : null;
        return new Order(def.index(), def.options().isEmpty() || number != null ? -1 : 0, scope.scope(), form,
                scope.radius(), number);
    }

    /** The whole number a typed text stands for, or null when it is none (empty, a lone minus, beyond an int). */
    @Nullable
    public static Integer integer(String text) {
        try {
            return Integer.parseInt(text.trim());
        }
        catch (NumberFormatException none) {
            return null;
        }
    }

    /** What a number box takes while it is typed in: a minus sign and digits, no more than an int has. */
    public static boolean integerText(String text) {
        return text.length() <= 11 && text.matches("-?\\d*");
    }

    /** Whether a typed rule has the number it is written with; any other rule is always whole. */
    public static boolean complete(RuleDef def, Order order) {
        return !def.integer() || order.integerValue() != null;
    }

    /** The bounds of a typed rule as the page shows them, "0 2013 64"; empty for any other rule. */
    public static String bounds(RuleDef def) {
        return def.integer() ? def.bounds().min() + " " + EN_DASH + " " + def.bounds().max() : "";
    }

    private static boolean flag(Map<String, Double> v, String key) {
        return v.getOrDefault(key, 1.0) != 0;
    }

    @Nullable
    private static Component corpse(@Nullable Limits corpse, Predicate<Map<String, Double>> ok) {
        CorpseLimitText.Unlock u = CorpseLimitText.unlock(corpse, ok);
        return u.allowed() ? null : u.reason();
    }

    @Nullable
    private static Component server(View view, RuleDef def, Scope scope, Form form) {
        StateCode status = view.availability(def.index(), scope, form);
        return status == StateCode.OK ? null : status.label();
    }

    /** What the rule itself takes: sanctuary, keep inventory and the sky fixed for good have parts of their own. */
    @Nullable
    public static Component ruleReason(RuleDef def, @Nullable Limits corpse) {
        for (Map.Entry<String, String> e : RULE_FLAGS.entrySet()) {
            if (def.is(e.getKey())) {
                return corpse(corpse, v -> flag(v, e.getValue()));
            }
        }
        return null;
    }

    /** What an option takes: a gravity factor between the limits' lowest and highest. */
    @Nullable
    public static Component optionReason(RuleDef def, int option, @Nullable Limits corpse) {
        if (!def.is("environment_gravity") || option < 0 || option >= def.options().size()) {
            return null;
        }
        Double factor = GRAVITY.get(def.options().get(option));
        if (factor == null) {
            return null;
        }
        return corpse(corpse, v -> v.getOrDefault("min_gravity", Double.NEGATIVE_INFINITY) <= factor
                && factor <= v.getOrDefault("max_gravity", Double.POSITIVE_INFINITY));
    }

    private static boolean wholeDimension(Scope scope) {
        return scope == Scope.DIMENSION || scope == Scope.UNIVERSE;
    }

    /** An environment rule inscribed on a whole dimension fixes it for good, which takes all ten. */
    @Nullable
    private static String fixedFlag(RuleDef def, Scope scope, Form form) {
        if (!wholeDimension(scope) || form != Form.INSCRIBED) {
            return null;
        }
        for (Map.Entry<String, String> e : FIXED.entrySet()) {
            if (def.is(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    /**
     * What a scope takes with the chosen form: a radius within the limit, the whole dimension, the server's word. The
     * weather or the time set once takes no part (the server's own predicate, TW-WR-1).
     */
    @Nullable
    public static Component scopeReason(RuleDef def, ScopeChoice choice, Form form, View view,
            @Nullable Limits corpse) {
        if (def.oneShotChange(choice.scope(), form)) {
            return server(view, def, choice.scope(), form);
        }
        Component why = switch (choice.scope()) {
            case RADIUS -> corpse(corpse, v -> v.getOrDefault("max_radius", Double.POSITIVE_INFINITY)
                    >= choice.radius());
            case DIMENSION, UNIVERSE -> corpse(corpse, v -> flag(v, "dimension"));
            case REALM -> null;
        };
        if (why == null) {
            why = outsideRealmReason(def, choice.scope(), corpse);
        }
        if (why == null) {
            String fixed = fixedFlag(def, choice.scope(), form);
            why = fixed != null ? corpse(corpse, v -> flag(v, fixed)) : null;
        }
        return why != null ? why : server(view, def, choice.scope(), form);
    }

    /** What a rule takes on a scope other than his own Heaven: holding the time takes its own part there. */
    @Nullable
    public static Component outsideRealmReason(RuleDef def, Scope scope, @Nullable Limits corpse) {
        if (scope == Scope.REALM) {
            return null;
        }
        for (Map.Entry<String, String> e : OUTSIDE_REALM_FLAGS.entrySet()) {
            if (def.is(e.getKey())) {
                return corpse(corpse, v -> flag(v, e.getValue()));
            }
        }
        return null;
    }

    /** What a form takes on the chosen scope: inscribing, the sky fixed for good, the server's word. */
    @Nullable
    public static Component formReason(RuleDef def, Form form, Scope scope, View view, @Nullable Limits corpse) {
        if (def.oneShotChange(scope, form)) {
            return server(view, def, scope, form);
        }
        Component why = form == Form.INSCRIBED ? corpse(corpse, v -> flag(v, "written")) : null;
        if (why == null) {
            String fixed = fixedFlag(def, scope, form);
            why = fixed != null ? corpse(corpse, v -> flag(v, fixed)) : null;
        }
        return why != null ? why : server(view, def, scope, form);
    }

    /**
     * The line while a world rule waits (H1-D14): one world rule waits at a time (server brief 6: one assignment per
     * target, and WORLD is one target), so writing another replaces it; it names the one waiting. Null when none waits.
     */
    @Nullable
    public static Component pendingNote(@Nullable Order pending) {
        if (pending == null) {
            return null;
        }
        RuleDef def = WorldModel.def(pending.ruleIndex());
        return Component.translatable("gui.rotp_twoh.world.replaces", def != null ? def.nameWith(pending)
                : Component.literal("?"));
    }

    /** How many rules he may hold at once: one more than he holds must fit the limit. */
    @Nullable
    public static Component countReason(View view, @Nullable Limits corpse) {
        int own = view.ownRules();
        return corpse(corpse, v -> v.getOrDefault("max_active", Double.POSITIVE_INFINITY) > own);
    }

    /** The cap on rules at once the corpse sets now, or -1 for none. */
    public static int countCap(@Nullable Limits corpse) {
        if (corpse == null) {
            return -1;
        }
        double cap = corpse.values().getOrDefault("max_active", Double.POSITIVE_INFINITY);
        return CorpseCaps.unlimited(cap) ? -1 : (int) cap;
    }

    /** Why this order cannot be written now, or null: the rule, its option, its scope, its form, the count. */
    @Nullable
    public static Component reason(RuleDef def, Order order, View view, @Nullable Limits corpse) {
        Component why = ruleReason(def, corpse);
        if (why == null) {
            why = optionReason(def, order.optionIndex(), corpse);
        }
        if (why == null) {
            why = scopeReason(def, new ScopeChoice(order.scope(), order.radius()), order.form(), view, corpse);
        }
        if (why == null) {
            why = formReason(def, order.form(), order.scope(), view, corpse);
        }
        if (why == null && !def.oneShotChange(order.scope(), order.form())) {
            why = countReason(view, corpse);
        }
        return why;
    }

    /**
     * The note under a rule's price: only what cannot be seen on the page, that a whole dimension inscribed stays so for
     * good (owner, 2026-11-27: notes that explain the rules go; the price already holds every factor). The weather or
     * the time set once stays nowhere, so it has no such note.
     */
    public static List<Component> notes(RuleDef def, Order order) {
        List<Component> out = new ArrayList<>();
        if (order.scope() == Scope.DIMENSION && order.form() == Form.INSCRIBED
                && !def.oneShotChange(order.scope(), order.form())) {
            out.add(Component.translatable("gui.rotp_twoh.world.forever"));
        }
        return out;
    }
}
