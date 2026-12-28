package rotp.addons.twoh.worldrules;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * An immutable, validated world rule declared by a datapack.
 *
 * @param denial    what a rule forbids; of a rule that heals, the harm it turns into healing
 * @param damageTag the damage types of that harm where {@code denial} is {@link Denial#DAMAGE_TYPE}, else null
 */
public record WorldRuleDefinition(ResourceLocation id, boolean enabled, String group, Handler handler,
        @Nullable Denial denial, @Nullable TagKey<DamageType> damageTag, List<String> options, Set<Scope> scopes,
        Set<Form> forms, double baseCost, @Nullable GameruleParameter gamerule, double globalBaseCost) {
    private static final int WAVE = 3;
    static final int MAX_WIRE_TEXT = 512;
    /** Being healed by a harm costs this many times what being spared it costs. */
    private static final double HEALING_COST_FACTOR = 2;
    private static final Set<String> FIELDS = Set.of(
            "enabled", "group", "handler", "params", "options", "base_cost", "scopes", "forms", "wave");
    private static final Set<Scope> DENIAL_SCOPES = EnumSet.of(
            Scope.AREA, Scope.REALM, Scope.DIMENSION, Scope.UNIVERSE);
    private static final List<String> WEATHER_OPTIONS = List.of("clear", "rain", "thunder");
    private static final List<String> TIME_OPTIONS = List.of("sunrise", "noon", "sunset", "midnight");

    public WorldRuleDefinition(ResourceLocation id, boolean enabled, String group, Handler handler,
            @Nullable Denial denial, @Nullable TagKey<DamageType> damageTag, List<String> options,
            Set<Scope> scopes, Set<Form> forms, double baseCost, @Nullable GameruleParameter gamerule) {
        this(id, enabled, group, handler, denial, damageTag, options, scopes, forms, baseCost, gamerule,
                defaultGlobalBase(handler, baseCost));
    }

    public WorldRuleDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(handler, "handler");
        if (id.getPath().isEmpty() || id.toString().length() > MAX_WIRE_TEXT) {
            throw new IllegalArgumentException("Invalid rule id " + id);
        }
        if (group.length() > MAX_WIRE_TEXT || !group.matches("[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("Invalid group " + group);
        }
        if (!Double.isFinite(baseCost) || baseCost < 0 || !Double.isFinite(globalBaseCost) || globalBaseCost < 0) {
            throw new IllegalArgumentException("Expected a finite, nonnegative base_cost");
        }
        if (scopes.isEmpty() || forms.isEmpty()) {
            throw new IllegalArgumentException("A rule must have a scope and a form");
        }
        scopes = Collections.unmodifiableSet(EnumSet.copyOf(scopes));
        forms = Collections.unmodifiableSet(EnumSet.copyOf(forms));
        options = List.copyOf(options);

        Set<Scope> allowedScopes = switch (handler) {
            case DENY, HEAL, ENV_WEATHER, ENV_TIME, ENV_GRAVITY -> DENIAL_SCOPES;
            case TIME_SET, TIME_HOLD -> Set.of(Scope.REALM, Scope.DIMENSION);
            case WEATHER_SET, WEATHER_HOLD, TICK_RATE, ECLIPTIC_SEASON_SET,
                    STARLIGHT_WEATHER_SET -> Set.of(Scope.DIMENSION);
            case GRAVITY -> Set.of(Scope.AREA);
            case GAMERULE -> Set.of(Scope.SERVER);
        };
        if (!allowedScopes.containsAll(scopes)) {
            throw new IllegalArgumentException("Invalid scopes for " + handler);
        }
        if ((WorldRulePreview.oneShot(handler) || handler == Handler.GAMERULE)
                && !forms.equals(Set.of(Form.INSCRIBED))) {
            throw new IllegalArgumentException("Expected only the inscribed form for " + handler);
        }

        List<String> allowedOptions = gamerule instanceof DynamicBooleanGamerule
                ? List.of("false", "true") : allowedOptions(handler, denial);
        if (options.isEmpty() != allowedOptions.isEmpty() || !allowedOptions.containsAll(options)
                || new HashSet<>(options).size() != options.size()) {
            throw new IllegalArgumentException("Invalid options for " + handler);
        }
        if ((handler == Handler.DENY || handler == Handler.HEAL) != (denial != null)
                || handler == Handler.HEAL && !denial.harm()
                || (denial == Denial.DAMAGE_TYPE) != (damageTag != null)
                || (handler == Handler.GAMERULE) != (gamerule != null)) {
            throw new IllegalArgumentException("Invalid parameters for " + handler);
        }
        if (gamerule != null) {
            String key = gamerule.key();
            if (!WorldRuleGameRuleIndex.validKey(key) || WorldRuleGameRuleIndex.hardExcluded(key)) {
                throw new IllegalArgumentException("Invalid game rule key " + key);
            }
        }
    }

    @Nullable
    public String gameruleValue() {
        return gamerule == null ? null : gamerule.text();
    }

    /** Whether this rule is about the harm this source does: it spares everybody that harm or turns it into healing. */
    boolean isAbout(DamageSource source) {
        return denial == Denial.EXPLOSION_ENTITY_DAMAGE ? source.is(DamageTypeTags.IS_EXPLOSION)
                : denial == Denial.DAMAGE_TYPE && source.is(damageTag);
    }

    /** Whether the file is a rule that heals, which can only be read after the rule it names. */
    static boolean heals(JsonObject json) {
        return json.get("handler") instanceof JsonPrimitive handler && handler.isString()
                && handler.getAsString().equalsIgnoreCase(Handler.HEAL.name());
    }

    /** @param others the rules read before this one; one that heals has its harm and its price from the one it names */
    static WorldRuleDefinition fromJson(ResourceLocation id, JsonObject json, Map<ResourceLocation, WorldRuleDefinition> others) {
        onlyFields(json, FIELDS, "rule");
        if (json.has("wave") && integer(json.get("wave"), "wave") != WAVE) {
            throw new IllegalArgumentException("World rules require wave " + WAVE);
        }
        boolean enabled = !json.has("enabled") || requireBoolean(json.get("enabled"), "enabled");
        String group = requireString(json.get("group"), "group");
        Handler handler = enumValue(Handler.class, requireString(json.get("handler"), "handler"));
        Set<Scope> scopes = enumSet(Scope.class, json.get("scopes"), "scopes");
        Set<Form> forms = enumSet(Form.class, json.get("forms"), "forms");
        if (handler == Handler.HEAL && json.has("base_cost")) {
            throw new IllegalArgumentException("A rule that heals has its price from params.harm, not from base_cost");
        }
        double baseCost = handler == Handler.HEAL ? 0 : number(json.get("base_cost"), "base_cost").getAsDouble();

        JsonObject params = new JsonObject();
        if (json.has("params")) {
            if (!json.get("params").isJsonObject()) {
                throw new IllegalArgumentException("Expected an object for params");
            }
            params = json.getAsJsonObject("params");
        }
        Denial denial = null;
        TagKey<DamageType> damageTag = null;
        GameruleParameter gamerule = null;
        double globalBase = defaultGlobalBase(handler, baseCost);
        switch (handler) {
            case DENY -> {
                denial = enumValue(Denial.class, requireString(params.get("what"), "params.what"));
                if (denial == Denial.DAMAGE_TYPE) {
                    onlyFields(params, Set.of("what", "damage_tag"), "params");
                    damageTag = TagKey.create(Registries.DAMAGE_TYPE, name(params.get("damage_tag"), "params.damage_tag"));
                }
                else {
                    onlyFields(params, Set.of("what"), "params");
                }
            }
            case HEAL -> {
                onlyFields(params, Set.of("harm"), "params");
                ResourceLocation spared = name(params.get("harm"), "params.harm");
                WorldRuleDefinition sparing = others.get(spared);
                if (sparing == null || sparing.handler() != Handler.DENY || !sparing.denial().harm()) {
                    throw new IllegalArgumentException("params.harm: " + spared + " is no rule against a harm");
                }
                denial = sparing.denial();
                damageTag = sparing.damageTag();
                baseCost = HEALING_COST_FACTOR * sparing.baseCost();
            }
            case GAMERULE -> {
                onlyFields(params, Set.of("key", "value"), "params");
                String key = requireString(params.get("key"), "params.key");
                JsonElement value = params.get("value");
                gamerule = value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                        ? new BooleanGamerule(key, value.getAsBoolean())
                        : new IntegerGamerule(key, integer(value, "params.value"));
            }
            case ENV_WEATHER, ENV_TIME, ENV_GRAVITY -> {
                onlyFields(params, Set.of("global_base_cost"), "params");
                if (params.has("global_base_cost")) {
                    globalBase = number(params.get("global_base_cost"), "params.global_base_cost").getAsDouble();
                }
            }
            default -> onlyFields(params, Set.of(), "params");
        }
        List<String> defaults = allowedOptions(handler, denial);
        List<String> options = json.has("options") ? strings(json.get("options"), "options", defaults.size()) : defaults;
        return new WorldRuleDefinition(id, enabled, group, handler, denial, damageTag, options, scopes, forms,
                baseCost, gamerule, globalBase);
    }

    /** A dimension or the universe starts from the rule's own base unless the rule names another; 0 where none applies. */
    private static double defaultGlobalBase(Handler handler, double baseCost) {
        return handler.environment() ? baseCost : 0;
    }

    private static List<String> allowedOptions(Handler handler, @Nullable Denial denial) {
        return switch (handler) {
            case DENY -> denial == Denial.CROP_GROWTH ? List.of("half_growth", "quarter_growth") : List.of();
            case WEATHER_SET -> WEATHER_OPTIONS;
            case TIME_SET -> TIME_OPTIONS;
            case ECLIPTIC_SEASON_SET -> List.of("ecliptic_spring", "ecliptic_summer", "ecliptic_autumn", "ecliptic_winter");
            case STARLIGHT_WEATHER_SET -> List.of("starlight_meteor_shower", "starlight_aurora");
            case ENV_WEATHER -> List.of("clear", "rain", "thunder", "snow");
            case ENV_TIME -> List.of("sunrise", "noon", "sunset", "midnight", "freeze");
            case ENV_GRAVITY -> List.of("zero", "low", "heavy_1_5", "heavy_2", "heavy_3", "heavy_4");
            default -> List.of();
        };
    }

    private static void onlyFields(JsonObject object, Set<String> allowed, String field) {
        for (String key : object.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException("Unknown field " + field + "." + key);
            }
        }
    }

    private static boolean requireBoolean(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Expected a boolean for " + field);
        }
        return value.getAsBoolean();
    }

    private static String requireString(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank()) {
            throw new IllegalArgumentException("Expected a nonempty string for " + field);
        }
        return value.getAsString();
    }

    private static ResourceLocation name(JsonElement value, String field) {
        String text = requireString(value, field);
        ResourceLocation name = ResourceLocation.tryParse(text);
        if (name == null || name.getPath().isEmpty() || text.indexOf(':') <= 0) {
            throw new IllegalArgumentException("Expected a name with its namespace for " + field + ": " + text);
        }
        return name;
    }

    private static JsonElement number(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected a number for " + field);
        }
        return value;
    }

    private static int integer(JsonElement value, String field) {
        try {
            return number(value, field).getAsBigDecimal().intValueExact();
        }
        catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Expected a whole number in int range for " + field, ex);
        }
    }

    private static List<String> strings(JsonElement value, String field, int limit) {
        if (value == null || !value.isJsonArray() || value.getAsJsonArray().size() > limit) {
            throw new IllegalArgumentException("Invalid list for " + field);
        }
        List<String> result = new ArrayList<>();
        for (JsonElement entry : value.getAsJsonArray()) {
            result.add(requireString(entry, field));
        }
        return result;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " " + value, ex);
        }
    }

    private static <E extends Enum<E>> Set<E> enumSet(Class<E> type, JsonElement value, String field) {
        EnumSet<E> result = EnumSet.noneOf(type);
        for (String entry : strings(value, field, type.getEnumConstants().length)) {
            if (!result.add(enumValue(type, entry))) {
                throw new IllegalArgumentException("Duplicate entry in " + field);
            }
        }
        return result;
    }

    public enum Scope { AREA, REALM, DIMENSION, UNIVERSE, SERVER }

    public enum Form { INSCRIBED, HELD }

    public enum Handler {
        DENY, WEATHER_SET, TIME_SET, WEATHER_HOLD, TIME_HOLD, GRAVITY, TICK_RATE, GAMERULE,
        ENV_WEATHER, ENV_TIME, ENV_GRAVITY, ECLIPTIC_SEASON_SET, STARLIGHT_WEATHER_SET, HEAL;

        boolean environment() {
            return this == ENV_WEATHER || this == ENV_TIME || this == ENV_GRAVITY;
        }

        public boolean adapter() {
            return this == ECLIPTIC_SEASON_SET || this == STARLIGHT_WEATHER_SET;
        }
    }

    public enum Denial {
        EXPLOSION_BLOCK_DAMAGE, EXPLOSION_ENTITY_DAMAGE, BLOCK_BREAK, BLOCK_PLACE, FIRE_SPREAD, MOB_GRIEFING,
        SPAWN_HOSTILE, SPAWN_ALL, PVP, DAMAGE_TYPE, PLAYER_DAMAGE, TELEPORT, HUNGER, NATURAL_REGEN, DEATH_DROPS,
        CROP_GROWTH, MONSTER_LOOT, MONSTER_EXPERIENCE, FARMLAND_TRAMPLING, ANIMAL_BREEDING, FISHING_LOOT,
        MONSTER_TARGET_PLAYERS, HARMFUL_STATUS;

        /** Whether this is one kind of harm, which a rule can also turn into healing. */
        boolean harm() {
            return this == DAMAGE_TYPE || this == EXPLOSION_ENTITY_DAMAGE;
        }
    }

    public sealed interface GameruleParameter permits BooleanGamerule, IntegerGamerule, DynamicBooleanGamerule,
            DynamicIntegerGamerule {
        String key();

        default String text() {
            return switch (this) {
                case BooleanGamerule parameter -> Boolean.toString(parameter.value());
                case IntegerGamerule parameter -> Integer.toString(parameter.value());
                case DynamicBooleanGamerule parameter -> Boolean.toString(parameter.defaultValue());
                case DynamicIntegerGamerule parameter -> Integer.toString(parameter.defaultValue());
            };
        }
    }

    public record BooleanGamerule(String key, boolean value) implements GameruleParameter {}

    public record IntegerGamerule(String key, int value) implements GameruleParameter {}

    public record DynamicBooleanGamerule(String key, boolean defaultValue) implements GameruleParameter {}

    public record DynamicIntegerGamerule(String key, int defaultValue, int min, int max) implements GameruleParameter {
        public DynamicIntegerGamerule {
            if (min > max) throw new IllegalArgumentException("Invalid gamerule interval for " + key);
        }
    }
}
