package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.InputKind;
import rotp.addons.twoh.net.OverwriteWire.IntegerBounds;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.worldrules.WorldRuleDefinition;
import rotp.addons.twoh.worldrules.WorldRulePreview;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.ResourceLocation;

/**
 * The World tab's data (frontend brief 5.5 and 16.3; ADDENDUM-52), in the client's own shape: the world rules of the
 * catalogue, and the page's view of the world (the rules in force in this dimension, what the server says each rule,
 * scope and form allows, the restore of each inscribed zone, other users' dimension effects). Only the payload adapter
 * fills it; the page reads it.
 */
public final class WorldModel {
    /** The radii an area rule offers (server brief 10.1). */
    public static final int[] RADII = {16, 32, 64};

    /**
     * The design's section-6 groups, ADDENDUM-52's environment, and the game rule categories of the automatic rules
     * (they borrow 9 px art drawn for something else until their own is drawn); a data pack's own group is OTHER. The
     * order is the order of the group row. {@code art} is the sprite's path under {@code overwrite/}.
     */
    public enum RuleGroup {
        PROTECTION("group/protection"), COMBAT("group/combat"), SKY("group/sky"), PHYSICS("group/physics"),
        ENVIRONMENT("group/environment"), PLAYER("group/vital"), MOBS("group/existence"), SPAWNING("group/position"),
        DROPS("group/item"), UPDATES("group/time"), CHAT("hud/state_on_me"), MISC("world/other"),
        OTHER("group/protection");

        private final String art;

        RuleGroup(String art) {
            this.art = art;
        }

        public static RuleGroup of(String name) {
            return OwCodes.parse(RuleGroup.class, name, OTHER);
        }

        public ResourceLocation sprite() {
            return OwCodes.sprite(art);
        }
    }

    /**
     * One group of the rule list, told apart by the server's key (a game rule category's own, or a rule pack's); {@code
     * name} is the raw group name the first of its rules came with.
     */
    public record Group(String key, String name) {
        public RuleGroup kind() {
            return RuleGroup.of(name);
        }

        public Component label() {
            return Component.translatableWithFallback(key, name);
        }

        public ResourceLocation sprite() {
            return kind().sprite();
        }
    }

    /** The groups the rules fall into: the designed ones in their order, then the others in the order they came. */
    public static List<Group> groups(List<RuleDef> rules) {
        List<Group> out = new ArrayList<>();
        for (RuleDef def : rules) {
            Group group = def.inGroup();
            if (!out.contains(group)) {
                out.add(group);
            }
        }
        out.sort(Comparator.comparingInt((Group g) -> g.kind().ordinal()));
        return out;
    }

    /** Where a rule acts; RADIUS is the server's AREA. */
    public enum Scope {
        RADIUS, REALM, DIMENSION, UNIVERSE;

        public WorldRuleDefinition.Scope server() {
            return this == RADIUS ? WorldRuleDefinition.Scope.AREA : WorldRuleDefinition.Scope.valueOf(name());
        }
    }

    /** How a rule is written: once and for good, or held while paid for (the server's MAINTAINED). */
    public enum Form {
        INSCRIBED, HELD;

        public WorldRuleDefinition.Form server() {
            return WorldRuleDefinition.Form.valueOf(name());
        }

        public Component label() {
            return Component.translatable("gui.rotp_twoh.world.form." + OwCodes.lower(this));
        }

        /** Of a rule that is already in force. */
        public Component state() {
            return this == INSCRIBED ? Component.translatable("gui.rotp_twoh.world.form.inscribed.state") : label();
        }
    }

    /** The environment rules have icons of their own; the rest show their group's until theirs are drawn. */
    private static final Set<String> RULE_ICONS = Set.of("environment_weather", "environment_time",
            "environment_gravity");

    /**
     * One rule of the catalogue; {@code index} is what a request names. {@code handler} is the server's, from the synced
     * price definitions (null when the server sent none): the page asks the server's own predicates with it. The keys are
     * the server's: an automatic game rule names itself, its description and its group by the game's own words. {@code
     * input} says what the rule takes (a choice among the options, a typed whole number inside {@code bounds}), and
     * {@code defaultValue} is that number's vanilla default; {@code rawKey} is the game rule's own name, which stands in
     * for a name the language does not have.
     */
    public record RuleDef(int index, ResourceLocation id, String group, List<String> options, List<Scope> scopes,
            List<Form> forms, double baseCost, @Nullable WorldRuleDefinition.Handler handler, String nameKey,
            String descriptionKey, String groupKey, InputKind input, @Nullable IntegerBounds bounds,
            @Nullable Integer defaultValue, @Nullable String rawKey) {
        public RuleDef {
            options = List.copyOf(options);
            scopes = List.copyOf(scopes);
            forms = List.copyOf(forms);
        }

        public RuleDef(int index, ResourceLocation id, String group, List<String> options, List<Scope> scopes,
                List<Form> forms, double baseCost, @Nullable WorldRuleDefinition.Handler handler, String nameKey,
                String descriptionKey) {
            this(index, id, group, options, scopes, forms, baseCost, handler, nameKey, descriptionKey,
                    "overwrite.rotp_twoh.group." + group, options.isEmpty() ? InputKind.NONE : InputKind.CHOICE, null,
                    null, null);
        }

        public RuleDef(int index, ResourceLocation id, String group, List<String> options, List<Scope> scopes,
                List<Form> forms, double baseCost, @Nullable WorldRuleDefinition.Handler handler) {
            this(index, id, group, options, scopes, forms, baseCost, handler,
                    id.toLanguageKey("overwrite.rotp_twoh.rule"), id.toLanguageKey("overwrite.rotp_twoh.rule", "desc"));
        }

        public RuleDef(int index, ResourceLocation id, String group, List<String> options, List<Scope> scopes,
                List<Form> forms, double baseCost) {
            this(index, id, group, options, scopes, forms, baseCost, null);
        }

        /** The weather or the time set once on the whole dimension (WorldRulePreview.oneShotChange). */
        public boolean oneShotChange(Scope scope, Form form) {
            return WorldRulePreview.oneShotChange(handler, scope.server(), form.server());
        }

        /** Whether he may choose the full price for it in his own Dark Dimension (WorldRulePreview.hasRealmSwitch). */
        public boolean hasRealmSwitch(Scope scope, Form form) {
            return WorldRulePreview.hasRealmSwitch(handler, scope.server(), form.server(), true);
        }

        int preferredHoldSeconds() {
            return forms.contains(Form.HELD) ? OwPrefs.holdSeconds(new HoldKey(HoldDomain.RULE, id)) : 0;
        }

        public RuleGroup groupKind() {
            return RuleGroup.of(group);
        }

        public Group inGroup() {
            return new Group(groupKey, group);
        }

        /** Whether the rule takes a typed whole number, which stays within its bounds. */
        public boolean integer() {
            return input == InputKind.INTEGER && bounds != null;
        }

        public int clampInteger(int value) {
            return bounds == null ? value : Math.clamp(value, bounds.min(), bounds.max());
        }

        /** The number a first order starts from: the rule's present value when the server told it, else its default. */
        public int initialInteger(@Nullable Integer current) {
            int start = current != null ? current : defaultValue != null ? defaultValue : bounds != null ? bounds.min() : 0;
            return clampInteger(start);
        }

        public String key() {
            return id.toLanguageKey("overwrite.rotp_twoh.rule");
        }

        public Component name() {
            return Component.translatableWithFallback(nameKey, rawKey != null ? rawKey : OwText.words(id.toString()));
        }

        public Component desc() {
            return Component.translatableWithFallback(descriptionKey, "");
        }

        public Component option(int i) {
            String o = i >= 0 && i < options.size() ? options.get(i) : "";
            return Component.translatableWithFallback("overwrite.rotp_twoh.option." + o, OwText.words(o));
        }

        /** "Local Weather: Snow", or the name alone for a rule without options. */
        public Component nameWith(int option) {
            return options.isEmpty() ? name()
                    : Component.translatable("gui.rotp_twoh.world.rule_option", name(), option(option));
        }

        /** "Max Entity Cramming: 10" for a typed number, else as for the option. */
        public Component nameWith(int option, @Nullable Integer integerValue) {
            return integer() && integerValue != null
                    ? Component.translatable("gui.rotp_twoh.world.rule_option", name(),
                            Component.literal(Integer.toString(integerValue)))
                    : nameWith(option);
        }

        public Component nameWith(Order order) {
            return nameWith(order.optionIndex(), order.integerValue());
        }

        public ResourceLocation icon() {
            return TheWorldOverHeavenAddon.MOD_ID.equals(id.getNamespace()) && RULE_ICONS.contains(id.getPath())
                    ? OwCodes.sprite("rule/" + id.getPath()) : groupKind().sprite();
        }

        public boolean is(String path) {
            return TheWorldOverHeavenAddon.MOD_ID.equals(id.getNamespace()) && path.equals(id.getPath());
        }
    }

    /**
     * A rule in force in this dimension, or one of his own inscriptions elsewhere ({@link Restore#active()});
     * {@code index} is its row, which a restore names. {@code integerValue} is the number a typed rule was written with.
     */
    public record Zone(int index, long id, int ruleIndex, int optionIndex, Scope scope, @Nullable BlockPos center,
            int radius, String owner, Form form, @Nullable Integer integerValue, long holdEndsAt, boolean owned) {
        public Zone(int index, long id, int ruleIndex, int optionIndex, Scope scope, @Nullable BlockPos center,
                int radius, String owner, Form form, @Nullable Integer integerValue) {
            this(index, id, ruleIndex, optionIndex, scope, center, radius, owner, form, integerValue, 0, false);
        }

        public Zone(int index, long id, int ruleIndex, int optionIndex, Scope scope, @Nullable BlockPos center,
                int radius, String owner, Form form) {
            this(index, id, ruleIndex, optionIndex, scope, center, radius, owner, form, null);
        }

        public long ticksLeft(long now) {
            return holdEndsAt == 0 ? -1 : Math.max(0, holdEndsAt - now);
        }
    }

    /** Undoing an inscribed zone; {@code dimension} names the place of one bound to a dimension. */
    public record Restore(long price, StateCode status, boolean active, @Nullable ResourceLocation dimension) {}

    /**
     * What the server says one rule, scope and form allows this user now; {@code currentValue} is the game rule's value
     * in the world now (a Boolean as 0 or 1), when the rule is a game rule.
     */
    public record Availability(int ruleIndex, Scope scope, Form form, StateCode status, @Nullable Integer currentValue) {
        public Availability(int ruleIndex, Scope scope, Form form, StateCode status) {
            this(ruleIndex, scope, form, status, null);
        }
    }

    /** Another user's effect on this dimension (brief 16.3); {@code index} is its row, which a cancel or alter names. */
    public record Effect(int index, long id, String type, String owner, double magnitude, String unit,
            boolean alterable, double min, double max, @Nullable Component name, String key) {
        public Effect(int index, long id, String type, String owner, double magnitude, String unit, boolean alterable,
                double min, double max) {
            this(index, id, type, owner, magnitude, unit, alterable, min, max, null, type + "|" + owner);
        }

        /** The provider's name, resolved by the viewer's language, or the effect type when unnamed. */
        public Component label() {
            if (name != null && !(name.getContents() instanceof PlainTextContents text
                    && text.text().isBlank() && name.getSiblings().isEmpty())) {
                return name;
            }
            return Component.translatableWithFallback("gui.rotp_twoh.world.effect." + type, type);
        }

        /** Which effect this row is: a request names the row, so the same row naming another effect is a new one. */
        public String identity() {
            return key + "|" + owner;
        }

        public ResourceLocation glyph() {
            return OwCodes.sprite("world/" + (GLYPHS.contains(type) ? type : "other"));
        }
    }

    private static final Set<String> GLYPHS = Set.of("time_stop", "time_erase", "acceleration", "slow_field",
            "rewind_anchor", "gravity", "weather", "other");

    /** The page session's view of the world. */
    public record View(SessionNonce nonce, List<Zone> zones, List<Availability> rules, int dimensionCount,
            Map<Long, Restore> restores, List<Effect> effects, int ownRules) {
        public static final View EMPTY = new View(OwModel.NO_SESSION, List.of(), List.of(), 1, Map.of(), List.of(), 0);

        public View {
            zones = List.copyOf(zones);
            rules = List.copyOf(rules);
            restores = Map.copyOf(restores);
            effects = List.copyOf(effects);
        }

        /** The server's word on a rule, scope and form; OK when it said nothing about them. */
        public StateCode availability(int ruleIndex, Scope scope, Form form) {
            for (Availability a : rules) {
                if (a.ruleIndex() == ruleIndex && a.scope() == scope && a.form() == form) {
                    return a.status();
                }
            }
            return StateCode.OK;
        }

        @Nullable
        public Restore restore(long zoneId) {
            return restores.get(zoneId);
        }

        /** The rows in force here, or his own inscriptions that do not act here. */
        public List<Zone> zones(boolean here) {
            return zones.stream().filter(zone -> {
                Restore restore = restore(zone.id());
                return here == (restore == null || restore.active());
            }).toList();
        }

        /** The game rule's value in the world now, as the server last said it; null when it said none. */
        @Nullable
        public Integer currentValue(int ruleIndex) {
            for (Availability a : rules) {
                if (a.ruleIndex() == ruleIndex && a.currentValue() != null) {
                    return a.currentValue();
                }
            }
            return null;
        }
    }

    /**
     * A world rule as the page writes it: the rule, its option, scope, radius (for RADIUS only) and form. A rule that
     * takes a typed whole number carries it in {@code integerValue} and no option (-1). {@code permanent}: he pays the full
     * price in his own Dark Dimension ({@link RealmAnswer}).
     */
    public record Order(int ruleIndex, int optionIndex, Scope scope, Form form, int radius,
            @Nullable Integer integerValue, int holdSeconds, boolean permanent) {
        public Order {
            radius = scope == Scope.RADIUS ? radius : 0;
            if (holdSeconds < 0) throw new IllegalArgumentException("Negative hold duration");
            if (form != Form.HELD) holdSeconds = 0;
        }

        public Order(int ruleIndex, int optionIndex, Scope scope, Form form, int radius, @Nullable Integer integerValue,
                int holdSeconds) {
            this(ruleIndex, optionIndex, scope, form, radius, integerValue, holdSeconds, false);
        }

        public Order(int ruleIndex, int optionIndex, Scope scope, Form form, int radius, @Nullable Integer integerValue) {
            this(ruleIndex, optionIndex, scope, form, radius, integerValue, 0);
        }

        public Order(int ruleIndex, int optionIndex, Scope scope, Form form, int radius) {
            this(ruleIndex, optionIndex, scope, form, radius, null);
        }

        public Order withOption(int option) {
            return new Order(ruleIndex, option, scope, form, radius, integerValue, holdSeconds, permanent);
        }

        public Order withScope(Scope next, int nextRadius) {
            return new Order(ruleIndex, optionIndex, next, form, nextRadius, integerValue, holdSeconds, permanent);
        }

        public Order withForm(Form next) {
            if (next == form) return this;
            RuleDef rule = def(ruleIndex);
            int seconds = next == Form.HELD && rule != null ? rule.preferredHoldSeconds() : 0;
            return new Order(ruleIndex, optionIndex, scope, next, radius, integerValue, seconds, permanent);
        }

        public Order withInteger(@Nullable Integer value) {
            return new Order(ruleIndex, optionIndex, scope, form, radius, value, holdSeconds, permanent);
        }

        public Order withHoldSeconds(int seconds) {
            return new Order(ruleIndex, optionIndex, scope, form, radius, integerValue, seconds, permanent);
        }

        public Order withPermanent(boolean whole) {
            return new Order(ruleIndex, optionIndex, scope, form, radius, integerValue, holdSeconds, whole);
        }
    }

    private static List<RuleDef> defs = List.of();
    private static View view = View.EMPTY;

    private WorldModel() {}

    public static void acceptDefs(List<RuleDef> rules) {
        defs = List.copyOf(rules);
    }

    public static List<RuleDef> defs() {
        return defs;
    }

    @Nullable
    public static RuleDef def(int index) {
        return index >= 0 && index < defs.size() ? defs.get(index) : null;
    }

    public static void acceptView(View next) {
        view = next;
    }

    public static View view() {
        return view;
    }

    public static void reset() {
        defs = List.of();
        view = View.EMPTY;
    }

    /** The server compares UUIDs. The displayed owner can be stale or ambiguous. */
    public static boolean own(Zone zone, @Nullable String playerName) {
        return zone.owned();
    }

    /** The scope's words on a zone row: "Radius 64", "My Heaven", "Steve's Heaven", "Whole dimension", "Universe". */
    public static Component scopeLabel(Scope scope, int radius, @Nullable String owner, boolean own) {
        return switch (scope) {
            case RADIUS -> Component.translatable("gui.rotp_twoh.world.scope.radius", radius);
            case REALM -> own || owner == null ? Component.translatable("gui.rotp_twoh.world.scope.realm")
                    : Component.translatable("gui.rotp_twoh.world.scope.realm_of", owner);
            case DIMENSION -> Component.translatable("gui.rotp_twoh.world.scope.dimension");
            case UNIVERSE -> Component.translatable("gui.rotp_twoh.world.scope.universe");
        };
    }

    /** The universe factor the server prices by: half the dimension count, unrounded ("2", "2.5"). */
    public static String universeFactor(int dimensionCount) {
        double f = Math.max(1, dimensionCount) / 2.0;
        return f == Math.rint(f) ? Long.toString((long) f) : String.format(Locale.ROOT, "%.1f", f);
    }
}
