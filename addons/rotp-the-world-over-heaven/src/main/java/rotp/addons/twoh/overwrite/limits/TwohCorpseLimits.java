package rotp.addons.twoh.overwrite.limits;

import com.mojang.logging.LogUtils;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.overwrite.TierView;

public final class TwohCorpseLimits {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String D4C = "rotp_d4c";
    private static final String ITEM_CREATION = "item_creation";
    private static final String FORM_CHANGE = "change";
    private static final String LOOK = "look";
    private static final ResourceLocation FORM = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "form");
    private static final ResourceLocation ULTIMATE = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "ability/over_heaven");
    private static final ResourceLocation WORLD_RULE = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "world_rule");
    private static final ResourceLocation SANCTUARY = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "sanctuary");
    private static final ResourceLocation KEEP_INVENTORY = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "keep_inventory");
    private static final FileToIdConverter FILES = FileToIdConverter.json("rotp_twoh/corpse_limits");
    private static final Set<ResourceLocation> PARTS = CorpsePower.allPartIds();
    /** "eyes" stands in old data packs alone; "legs" is how a limit asks for both of them. */
    public static final ResourceLocation LEGACY_EYES = part("eyes");
    public static final ResourceLocation LEGS = part("legs");
    /** What a condition may name besides a single part, and the parts it takes, every one of them. */
    static final Map<ResourceLocation, Set<ResourceLocation>> PAIRS = Map.of(
            LEGACY_EYES, Set.of(CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE), LEGS, CorpsePower.BOTH_LEGS);
    private static final Limits UNRESTRICTED = new Limits(Map.of(), Map.of(), List.of(), Map.of(), Map.of());
    private static volatile BooleanSupplier enabled = () -> true;

    private TwohCorpseLimits() {}

    public static void configure(BooleanSupplier corpseUnlocks) {
        enabled = java.util.Objects.requireNonNull(corpseUnlocks);
    }

    public static ResourceLocation part(String name) {
        return ResourceLocation.fromNamespaceAndPath(D4C, "saint_corpse_" + name);
    }

    public static boolean restrictionsEnabled() {
        return ModList.get().isLoaded(D4C) && enabled.getAsBoolean();
    }

    /** Skills are available from the start. The head is an actual enhancement even when overwrites are unrestricted. */
    public static double overHeavenRadius(ServerPlayer player) {
        return forParts(ULTIMATE, CorpsePower.partIds(player)).number("radius", 8);
    }

    public static Limits limitsFor(ServerPlayer player, OverwriteOperationDefinition operation) {
        return limitsFor(player, operation.id());
    }

    public static Limits limitsFor(ServerPlayer player, ResourceLocation operation) {
        return forParts(operation, restrictionsEnabled() ? CorpsePower.partIds(player) : PARTS);
    }

    public static Limits forParts(ResourceLocation operation, Set<ResourceLocation> parts) {
        return OverwriteDefinitions.current().limits().forParts(operation, parts);
    }

    public static TierView tierView(ServerPlayer player, OverwriteOperationDefinition operation) {
        return OverwriteDefinitions.current().limits().tierView(operation.id(),
                CorpsePower.partIds(player), !restrictionsEnabled());
    }

    public static TwohWorldRules.Limits worldRuleLimits(ServerPlayer player) {
        if (!restrictionsEnabled()) return TwohWorldRules.Limits.UNRESTRICTED;
        var grade = limitsFor(player, WORLD_RULE);
        if (grade.values().isEmpty()) return TwohWorldRules.Limits.UNRESTRICTED;
        var forms = EnumSet.noneOf(Form.class);
        if (grade.enabled("maintained")) forms.add(Form.HELD);
        if (grade.enabled("written")) forms.add(Form.INSCRIBED);
        var scopes = EnumSet.of(Scope.AREA, Scope.REALM);
        if (grade.enabled("dimension")) {
            scopes.add(Scope.DIMENSION);
            scopes.add(Scope.UNIVERSE);
        }
        return new TwohWorldRules.Limits(rule -> permitsWorldRule(rule, grade), forms, scopes,
                (int) grade.number("max_radius", 16), (int) grade.number("max_active", 2),
                grade.number("min_gravity", 0.5), grade.number("max_gravity", 2),
                rule -> rule.handler() == WorldRuleDefinition.Handler.TIME_HOLD || permitsWorldRule(rule, grade));
    }

    private static boolean permitsWorldRule(WorldRuleDefinition rule, Limits grade) {
        if (SANCTUARY.equals(rule.id())) return grade.enabled("sanctuary");
        if (KEEP_INVENTORY.equals(rule.id())) return grade.enabled("keep_inventory");
        return switch (rule.handler()) {
            case WEATHER_HOLD -> grade.enabled("lock_weather");
            case TIME_HOLD -> grade.enabled("lock_time");
            case WEATHER_SET, TIME_SET, ENV_WEATHER, ENV_TIME, ENV_GRAVITY, GRAVITY, TICK_RATE, GAMERULE,
                    ECLIPTIC_SEASON_SET, STARLIGHT_WEATHER_SET -> true;
            default -> rule.group().equals("protection") || rule.group().equals("combat");
        };
    }

    static Limits resolve(@Nullable Rule rule, Set<ResourceLocation> held, boolean peak) {
        if (rule == null) {
            return UNRESTRICTED;
        }
        var parts = held.stream().filter(PARTS::contains).collect(Collectors.toUnmodifiableSet());
        var values = combine(rule, parts, peak);
        var gates = new HashMap<String, Gate>();
        rule.gates().forEach((variant, requirement) ->
                gates.put(variant, new Gate(requirement, requirement.satisfied(parts, peak))));
        return new Limits(values, rule.parts(), rule.tiers(), rule.peak(), gates);
    }

    /** Part upgrades apply in wire bit order, so two parts that set one key resolve the same way on every launch. */
    private static Map<String, Double> combine(Rule rule, Set<ResourceLocation> parts, boolean peak) {
        var values = new HashMap<>(rule.base());
        for (var part : CorpsePower.PART_IDS) {
            var changes = rule.parts().get(part);
            if (changes != null && parts.contains(part)) {
                values.putAll(changes);
            }
        }
        for (var tier : rule.tiers()) {
            if (tier.requirement().satisfied(parts, peak)) {
                values.putAll(tier.values());
            }
        }
        if (peak) {
            values.putAll(rule.peak());
        }
        return values;
    }

    static Map<ResourceLocation, Limits> snapshot(ServerPlayer player) {
        Catalog catalog = OverwriteDefinitions.current().limits();
        var held = CorpsePower.partIds(player);
        var effective = restrictionsEnabled() ? held : PARTS;
        return catalog.rules.keySet().stream().collect(Collectors.toUnmodifiableMap(
                Function.identity(), id -> catalog.forParts(id, id.equals(ULTIMATE) ? held : effective)));
    }

    public enum FormTarget { EMPTY, BLOCK, FLUID, FIRE, ITEM, OBJECT, ENTITY }

    /**
     * Derives the form branch from the server-resolved source and result. Player and self transformations use the peak tier.
     */
    public static Params formParams(FormTarget source, FormTarget result, boolean playerOrSelf,
            double magnitude, int quantity) {
        String variant = FORM_CHANGE;
        if (playerOrSelf) {
            variant = "player";
        } else if (source == FormTarget.EMPTY) {
            variant = result == FormTarget.ITEM ? ITEM_CREATION : "creation";
        } else if ((source == FormTarget.ENTITY) != (result == FormTarget.ENTITY)) {
            variant = "cross_category";
        }
        return new Params(magnitude, variant, quantity);
    }

    /**
     * The branch of a change that only gives this source another picture. For another player, a boss and a placed block it has a
     * threshold, for all else none. Both sides.
     */
    public static String lookVariant(FormTable.Source source, boolean boss) {
        return switch (source) {
            case PLAYER -> "look_player";
            case BLOCK -> "look_block";
            case LIVING -> boss ? "look_boss" : LOOK;
            default -> LOOK;
        };
    }

    /**
     * How long a change of form lasts that is asked for this time, in seconds; 0 = until it is undone. A time past what he
     * can have is shortened. Both sides.
     *
     * @param values         the writer's own limits of the form change while he makes a thing of himself, else none
     * @param longestSeconds the longest time the server lets anybody choose; it does not stand against "until undone"
     */
    public static int formSeconds(Map<String, Double> values, int askedSeconds, int longestSeconds) {
        int most = values.getOrDefault("self_form_duration_seconds", 0.0).intValue();
        if (askedSeconds == 0 && most == 0) return 0;
        int chosen = askedSeconds == 0 ? longestSeconds : Math.min(askedSeconds, longestSeconds);
        return most == 0 ? chosen : Math.min(chosen, most);
    }

    /** Whether he can become a small portal and not only one block of it, by the same limits. */
    public static boolean portalPatch(Map<String, Double> values) {
        return values.getOrDefault("self_portal_patch", 1.0) != 0;
    }

    /** The form executor provides ownership, ordinary-item eligibility, rarity and scarcity from server data. */
    public static boolean formItemEligible(Limits limits, boolean previouslyOwned, boolean ordinary,
            boolean commonRarity, double scarcity) {
        return previouslyOwned && ordinary && (!limits.enabled("common_only") || commonRarity)
                && Double.isFinite(scarcity) && scarcity >= 0 && scarcity <= limits.number("max_scarcity", Double.MAX_VALUE);
    }

    public static Decision check(ServerPlayer player, OverwriteOperationDefinition operation, Params params) {
        return check(player, operation.id(), params);
    }

    public static Decision check(ServerPlayer player, ResourceLocation operation, Params params) {
        var limits = limitsFor(player, operation);
        if (operation.equals(FORM) && !params.variant().equals(ITEM_CREATION)
                && !limits.gates().containsKey(params.variant())) {
            params = new Params(params.magnitude(), FORM_CHANGE, params.targetCount());
        }
        return evaluate(limits, params);
    }

    static Decision evaluate(Limits limits, Params params) {
        var gate = limits.gates().get(params.variant());
        if (gate != null && !gate.available()) {
            return new Decision(Status.DENY, params, gate.requirement());
        }
        gate = limits.gates().get("");
        if (gate != null && !gate.available()) {
            return new Decision(Status.DENY, params, gate.requirement());
        }
        double magnitude = limits.clamp(params.magnitude());
        int countCap = (int) limits.number("max_targets", Integer.MAX_VALUE);
        if (params.variant().equals(ITEM_CREATION)) {
            countCap = (int) limits.number("max_count", countCap);
        }
        int count = Math.min(params.targetCount(), countCap);
        if (magnitude == params.magnitude() && count == params.targetCount()) {
            return new Decision(Status.ALLOW, params, null);
        }
        return new Decision(Status.CLAMP, new Params(magnitude, params.variant(), count), null);
    }

    /** Variant and target count are determined by the server from validated target bindings. */
    public record Params(double magnitude, String variant, int targetCount) {
        public Params {
            java.util.Objects.requireNonNull(variant);
            if (!Double.isFinite(magnitude) || targetCount < 0) {
                throw new IllegalArgumentException("Invalid overwrite parameters");
            }
        }
    }

    public enum Status { ALLOW, CLAMP, DENY }

    public record Decision(Status status, Params params, @Nullable Requirement requirement) {}

    public enum Rejection { CORPSE_PART_REQUIRED, CORPSE_SPINE_AND_THREE_REQUIRED, CORPSE_ALL_NINE_REQUIRED }

    public record Requirement(@Nullable ResourceLocation part, int minimumParts, boolean allNine) {
        public Requirement {
            if (minimumParts < 0 || minimumParts > CorpsePower.PART_COUNT
                    || part != null && !PARTS.contains(part) && !PAIRS.containsKey(part)
                    || part == null && minimumParts == 0 && !allNine) {
                throw new IllegalArgumentException("Invalid corpse requirement");
            }
        }

        boolean satisfied(Set<ResourceLocation> parts, boolean peak) {
            boolean partMet = part == null || parts.containsAll(PAIRS.getOrDefault(part, Set.of(part)));
            return (!allNine || peak) && parts.size() >= minimumParts && partMet;
        }

        public Rejection rejection() {
            if (allNine) return Rejection.CORPSE_ALL_NINE_REQUIRED;
            if (minimumParts >= 3) return Rejection.CORPSE_SPINE_AND_THREE_REQUIRED;
            return Rejection.CORPSE_PART_REQUIRED;
        }
    }

    public record Gate(Requirement requirement, boolean available) {}

    public record Tier(Requirement requirement, Map<String, Double> values) {
        public Tier {
            values = Map.copyOf(values);
        }
    }

    public record Limits(Map<String, Double> values, Map<ResourceLocation, Map<String, Double>> upgrades,
            List<Tier> tiers, Map<String, Double> peak, Map<String, Gate> gates) {
        public Limits {
            values = Map.copyOf(values);
            upgrades = upgrades.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, entry -> Map.copyOf(entry.getValue())));
            tiers = List.copyOf(tiers);
            peak = Map.copyOf(peak);
            gates = Map.copyOf(gates);
            if (number(values, "min", -Double.MAX_VALUE) > number(values, "max", Double.MAX_VALUE)) {
                throw new IllegalArgumentException("Reversed corpse bounds");
            }
        }

        public double number(String key, double fallback) {
            return number(values, key, fallback);
        }

        private static double number(Map<String, Double> values, String key, double fallback) {
            return values.getOrDefault(key, fallback);
        }

        public boolean enabled(String key) {
            return number(key, 0) != 0;
        }

        public double clamp(double magnitude) {
            return Math.clamp(magnitude, number("min", -Double.MAX_VALUE), number("max", Double.MAX_VALUE));
        }
    }

    record Rule(Map<String, Double> base, Map<ResourceLocation, Map<String, Double>> parts,
            List<Tier> tiers, Map<String, Double> peak, Map<String, Requirement> gates) {
        static Rule read(JsonObject json) {
            fields(json, Set.of("base", "parts", "tiers", "peak", "gates"));
            var upgrades = new HashMap<ResourceLocation, Map<String, Double>>();
            var tiers = new ArrayList<Tier>();
            object(json, "parts").entrySet().forEach(entry -> {
                var part = requirePart(entry.getKey());
                var changes = values(entry.getValue().getAsJsonObject());
                if (PAIRS.containsKey(part)) {
                    if (tiers.stream().anyMatch(tier -> part.equals(tier.requirement().part()))) {
                        throw new IllegalArgumentException("Duplicate pair " + part);
                    }
                    tiers.add(new Tier(new Requirement(part, 0, false), changes));
                } else if (upgrades.putIfAbsent(part, changes) != null) {
                    throw new IllegalArgumentException("Duplicate part " + part);
                }
            });
            if (json.has("tiers")) {
                for (JsonElement element : json.getAsJsonArray("tiers")) {
                    JsonObject tier = element.getAsJsonObject();
                    fields(tier, Set.of("require", "values"));
                    tiers.add(new Tier(requirement(tier.getAsJsonObject("require")), values(object(tier, "values"))));
                }
            }
            var gates = new HashMap<String, Requirement>();
            object(json, "gates").entrySet().forEach(entry ->
                    gates.put(entry.getKey(), requirement(entry.getValue().getAsJsonObject())));
            var base = values(object(json, "base"));
            var peak = values(object(json, "peak"));
            var keys = new HashSet<>(base.keySet());
            upgrades.values().forEach(changes -> keys.addAll(changes.keySet()));
            tiers.forEach(tier -> keys.addAll(tier.values().keySet()));
            keys.addAll(peak.keySet());
            if (keys.size() > 64 || gates.size() > 64 || keys.stream().anyMatch(key -> key.length() > 128)
                    || gates.keySet().stream().anyMatch(key -> key.length() > 128)
                    || json.has("tiers") && json.getAsJsonArray("tiers").size() > 9) {
                throw new IllegalArgumentException("Corpse rule exceeds the limits payload");
            }
            checkRange(base);
            upgrades.values().forEach(changes -> checkOverlay(base, changes));
            tiers.forEach(tier -> checkOverlay(base, tier.values()));
            checkOverlay(base, peak);
            var rule = new Rule(base, Map.copyOf(upgrades), List.copyOf(tiers), peak, Map.copyOf(gates));
            rule.checkReachableBounds();
            return rule;
        }

        /** Overlays stack at run time, so every combination of held parts must still keep min at or below max. */
        private void checkReachableBounds() {
            var overlays = new ArrayList<Map<String, Double>>(parts.values());
            tiers.forEach(tier -> overlays.add(tier.values()));
            overlays.add(peak);
            if (overlays.stream().noneMatch(values -> values.containsKey("min") || values.containsKey("max"))) return;
            var ids = CorpsePower.PART_IDS;
            int all = (1 << ids.size()) - 1;
            for (int mask = 0; mask <= all; mask++) {
                var held = new HashSet<ResourceLocation>();
                for (int bit = 0; bit < ids.size(); bit++) {
                    if ((mask & 1 << bit) != 0) held.add(ids.get(bit));
                }
                checkRange(combine(this, held, mask == all));
            }
        }

        boolean usesLegacyEyes() {
            return tiers.stream().anyMatch(tier -> LEGACY_EYES.equals(tier.requirement().part()))
                    || gates.values().stream().anyMatch(gate -> LEGACY_EYES.equals(gate.part()));
        }

        private static void checkOverlay(Map<String, Double> base, Map<String, Double> changes) {
            var combined = new HashMap<>(base);
            combined.putAll(changes);
            checkRange(combined);
        }

        private static void checkRange(Map<String, Double> values) {
            if (values.getOrDefault("min", -Double.MAX_VALUE) > values.getOrDefault("max", Double.MAX_VALUE)) {
                throw new IllegalArgumentException("Reversed corpse bounds");
            }
        }
    }

    private static ResourceLocation requirePart(String name) {
        var part = name.contains(":") ? ResourceLocation.parse(name) : part(name);
        if (!PARTS.contains(part) && !PAIRS.containsKey(part)) {
            throw new IllegalArgumentException("Unknown corpse part " + name);
        }
        return part;
    }

    private static Requirement requirement(JsonObject json) {
        fields(json, Set.of("part", "minimum_parts", "all_nine"));
        if (json.has("part") && !json.getAsJsonPrimitive("part").isString()
                || json.has("minimum_parts") && !json.getAsJsonPrimitive("minimum_parts").isNumber()
                || json.has("all_nine") && !json.getAsJsonPrimitive("all_nine").isBoolean()) {
            throw new IllegalArgumentException("Invalid corpse requirement type");
        }
        return new Requirement(json.has("part") ? requirePart(json.get("part").getAsString()) : null,
                json.has("minimum_parts") ? json.get("minimum_parts").getAsBigDecimal().intValueExact() : 0,
                json.has("all_nine") && json.get("all_nine").getAsBoolean());
    }

    private static JsonObject object(JsonObject json, String key) {
        return json.has(key) ? json.getAsJsonObject(key) : new JsonObject();
    }

    private static void fields(JsonObject json, Set<String> names) {
        if (!names.containsAll(json.keySet())) {
            throw new IllegalArgumentException("Unknown corpse limit field in " + json.keySet());
        }
    }

    private static Map<String, Double> values(JsonObject json) {
        var values = new HashMap<String, Double>();
        json.entrySet().forEach(entry -> {
            var primitive = entry.getValue().getAsJsonPrimitive();
            double value = primitive.isBoolean() ? (primitive.getAsBoolean() ? 1 : 0) : primitive.getAsDouble();
            if ((!primitive.isBoolean() && !primitive.isNumber()) || !Double.isFinite(value)) {
                throw new IllegalArgumentException("Invalid limit " + entry.getKey());
            }
            if ((entry.getKey().equals("max_targets") || entry.getKey().equals("max_count"))
                    && (value < 0 || value > Integer.MAX_VALUE || value != Math.rint(value))) {
                throw new IllegalArgumentException("Invalid maximum target count");
            }
            values.put(entry.getKey(), value);
        });
        return Map.copyOf(values);
    }

    /** The operation loader publishes this catalogue alongside the definitions it governs. */
    public static final class Catalog {
        public static final Catalog EMPTY = new Catalog(Map.of());
        private final Map<ResourceLocation, Rule> rules;

        private Catalog(Map<ResourceLocation, Rule> rules) {
            this.rules = Map.copyOf(rules);
        }

        public boolean contains(ResourceLocation operation) {
            return rules.containsKey(operation);
        }

        public void validateExternal(ResourceLocation operation, Set<String> modes) {
            var rule = rules.get(operation);
            if (rule == null) throw new IllegalArgumentException("Missing corpse limit " + operation);
            for (var gate : rule.gates().keySet()) {
                if (!gate.isEmpty() && !modes.contains(gate)) {
                    throw new IllegalArgumentException("Unknown option gate " + operation + " / " + gate);
                }
            }
        }

        public Limits forParts(ResourceLocation operation, Set<ResourceLocation> parts) {
            return resolve(rules.get(operation), parts, parts.containsAll(PARTS));
        }

        /** Unrestricted grants peak tuning. Identity and possession always describe the real writer. */
        public TierView tierView(ResourceLocation operation, Set<ResourceLocation> held, boolean unrestricted) {
            var limits = forParts(operation, unrestricted ? PARTS : held);
            var gates = limits.gates().entrySet().stream().collect(Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, entry -> entry.getValue().available()));
            return new TierView(held, limits.values(), gates, unrestricted);
        }

        public static Catalog read(ResourceManager manager) {
            var result = new HashMap<ResourceLocation, Rule>();
            FILES.listMatchingResources(manager).forEach((file, resource) -> {
                try (var reader = resource.openAsReader()) {
                    var category = JsonParser.parseReader(reader).getAsJsonObject();
                    boolean legacyEyes = false;
                    for (var entry : category.entrySet()) {
                        String key = entry.getKey();
                        var id = key.contains(":") ? ResourceLocation.parse(key)
                                : ResourceLocation.fromNamespaceAndPath(file.getNamespace(), key);
                        var rule = Rule.read(entry.getValue().getAsJsonObject());
                        legacyEyes |= rule.usesLegacyEyes();
                        if (result.putIfAbsent(id, rule) != null) {
                            throw new IllegalArgumentException("Duplicate corpse limit " + id);
                        }
                    }
                    if (legacyEyes) {
                        LOGGER.warn("TWOH corpse limits {} uses legacy 'eyes', which requires both left_eye and right_eye", file);
                    }
                } catch (IOException | RuntimeException error) {
                    throw new IllegalArgumentException("Cannot read corpse limits " + file, error);
                }
            });
            if (result.size() > 1024) throw new IllegalArgumentException("Too many corpse limits for the rules payload");
            return new Catalog(result);
        }
    }
}
