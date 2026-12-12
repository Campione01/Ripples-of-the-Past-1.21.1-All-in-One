package rotp.addons.twoh.overwrite;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** The common representation of one datapack operation. */
public record OverwriteOperationDefinition(
        ResourceLocation id,
        boolean enabled,
        String group,
        Handler handler,
        Kind kind,
        int wave,
        List<Target> targets,
        Beneficial beneficial,
        double baseCost,
        Magnitude magnitude,
        List<String> options,
        List<Shape> shapes,
        JsonObject params,
        Voice voice,
        Category category,
        RealmPrice realmPrice,
        double openingCost,
        double costPerSecond,
        boolean batch
) {
    private static final Set<String> FIELDS = Set.of(
            "enabled", "group", "handler", "kind", "wave", "targets", "beneficial", "base_cost", "magnitude",
            "options", "shapes", "params", "voice", "category", "realm_price", "opening_cost", "cost_per_second", "batch");
    private static final Set<String> MAGNITUDE_FIELDS = Set.of(
            "min", "max", "step", "default", "reference", "exponent", "unit");
    private static final Set<String> WILL_OPTIONS = Set.of(
            "attack", "break", "place", "use_item", "containers", "craft", "jump", "move", "stand");
    private static final Set<String> ATTRIBUTE_OPERATIONS = Set.of(
            "add_value", "add_multiplied_base", "add_multiplied_total");
    private static final String DEFAULT_ABSOLUTE_ATTRIBUTE = "minecraft:generic.max_health";
    private static final String WORLD_EFFECT_TARGET = "world_effect";

    public OverwriteOperationDefinition {
        Objects.requireNonNull(id, "id");
        targets = List.copyOf(targets);
        options = List.copyOf(options);
        shapes = List.copyOf(shapes);
        params = params.deepCopy();
    }

    @Override
    public JsonObject params() {
        return params.deepCopy();
    }

    public String nameKey() {
        return "overwrite.rotp_twoh.op." + id.getNamespace() + "." + id.getPath();
    }

    public String descriptionKey() {
        return nameKey() + ".desc";
    }

    public String defaultOption() {
        if (handler == Handler.ATTR_SET && options.contains(DEFAULT_ABSOLUTE_ATTRIBUTE)) {
            return DEFAULT_ABSOLUTE_ATTRIBUTE;
        }
        return options.isEmpty() ? "" : options.getFirst();
    }

    public String resolvedOption(String option) {
        return option == null || option.isEmpty() ? defaultOption() : option;
    }

    public double defaultMagnitude() {
        return magnitude == null ? 0 : magnitude.defaultValue();
    }

    public double optionBaseCost(String option) {
        return switch (handler) {
            case EFFECT -> effect(resolvedOption(option)).get("base_cost").getAsDouble();
            case WILL_FORBID -> {
                JsonObject costs = params.getAsJsonObject("option_costs");
                String chosen = resolvedOption(option);
                yield costs != null && costs.has(chosen) ? costs.get(chosen).getAsDouble() : baseCost;
            }
            default -> baseCost;
        };
    }

    public boolean isBeneficial(double value, String option) {
        return switch (beneficial) {
            case YES -> true;
            case NO -> false;
            case BY_SIGN -> switch (handler) {
                case ATTRIBUTE -> Math.signum(value) == params.get("good_direction").getAsInt();
                case CURIOS_SLOTS -> value > 0;
                case EFFECT -> effect(resolvedOption(option)).get("beneficial").getAsBoolean();
                case SET_XP -> value > 0;
                case SET_FIRE, SET_FREEZE -> value == 0;
                default -> false;
            };
        };
    }

    public List<ResourceLocation> attributes() {
        if (handler != Handler.ATTRIBUTE) {
            return List.of();
        }
        List<ResourceLocation> attributes = new ArrayList<>();
        attributes.add(resourceId(readString(params.get("attribute"), "attribute"), "attribute"));
        if (params.has("additional_attributes")) {
            attributes.addAll(readList(params.get("additional_attributes"), "additional_attributes",
                    entry -> resourceId(entry, "additional_attributes")));
        }
        return List.copyOf(attributes);
    }

    public String attributeOperation() {
        return handler == Handler.ATTRIBUTE ? params.get("operation").getAsString() : "";
    }

    int attributeGoodDirection(String option) {
        JsonObject directions = params.getAsJsonObject("good_directions");
        if (directions != null && directions.has(option)) return directions.get(option).getAsInt();
        var resource = ResourceLocation.tryParse(option);
        return resource == null ? 0 : RegistryAttributes.sentiment(BuiltInRegistries.ATTRIBUTE.get(resource));
    }

    public RegistryAttributes.Input attributeInput() {
        return params.has("attribute_input")
                ? enumValue(RegistryAttributes.Input.class, params.get("attribute_input").getAsString())
                : RegistryAttributes.Input.VALUE;
    }

    public boolean fullRestore() {
        return handler == Handler.HEAL && params.has("full_restore") && params.get("full_restore").getAsBoolean();
    }

    public int effectMaxLevel(String option) {
        return handler == Handler.EFFECT ? effect(resolvedOption(option)).get("max_level").getAsInt() : 0;
    }

    public boolean acceptsParameters(double value, String option, String shape) {
        // A world effect supplies its own alteration bounds at runtime.
        if (!Double.isFinite(value) || (magnitude == null ? value != 0 && handler != Handler.WORLD_EFFECT_ALTER
                : !magnitude.accepts(value, handler.continuousValue()))) {
            return false;
        }
        if (handler == Handler.STAND_AWAKENING && value != Math.rint(value)) {
            return false;
        }
        if (handler == Handler.ATTR_SET && attributeInput() == RegistryAttributes.Input.TOGGLE
                && value != 0 && value != 1 || handler == Handler.CURIOS_SLOTS && value != Math.rint(value)) {
            return false;
        }
        String chosen = resolvedOption(option);
        if (!acceptsOption(chosen)) {
            return false;
        }
        if (shape != null && !shape.isEmpty()) {
            Shape parsed;
            try {
                parsed = enumValue(Shape.class, shape);
            }
            catch (IllegalArgumentException ignored) {
                return false;
            }
            if (shapes.isEmpty() ? parsed != Shape.SINGLE : !shapes.contains(parsed)) {
                return false;
            }
        }
        if (handler == Handler.EFFECT && value > effectMaxLevel(chosen)) {
            return false;
        }
        return !params.has("magnitudes") || params.getAsJsonArray("magnitudes").asList().stream()
                .anyMatch(entry -> entry.getAsDouble() == value);
    }

    private boolean acceptsOption(String option) {
        if (!options.isEmpty()) {
            return options.contains(option);
        }
        if (handler == Handler.CURIOS_SLOTS) return !option.isEmpty() && option.length() <= 128;
        if (handler.dynamicOptions()) {
            ResourceLocation id = ResourceLocation.tryParse(option);
            return id != null && option.indexOf(':') > 0 && !id.getPath().isEmpty();
        }
        return option.isEmpty();
    }

    private JsonObject effect(String option) {
        JsonObject value = params.getAsJsonObject("effects").getAsJsonObject(option);
        if (value == null) {
            throw new IllegalArgumentException("Unknown effect option " + option);
        }
        return value;
    }

    public static OverwriteOperationDefinition fromJson(ResourceLocation id, JsonObject json) {
        onlyFields(json, FIELDS, "operation");
        boolean enabled = json.has("enabled") ? readBoolean(json.get("enabled"), "enabled") : true;
        String group = readString(json.get("group"), "group");
        if (!group.matches("[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("Invalid group " + group);
        }
        Handler handler = enumValue(Handler.class, readString(json.get("handler"), "handler"));
        Kind kind = enumValue(Kind.class, readString(json.get("kind"), "kind"));
        int wave = wholeNumber(json.get("wave"), "wave");
        if (wave < handler.firstWave() || wave > 4) {
            throw new IllegalArgumentException("Invalid wave " + wave + " for " + key(handler));
        }
        List<Target> targets = readList(json.get("targets"), "targets", name -> readTarget(handler, name));
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("No target kinds");
        }
        List<String> options = optionalList(json, "options", Function.identity());
        JsonObject params = json.has("params") ? readObject(json.get("params"), "params") : new JsonObject();
        if (handler == Handler.ATTR_SET && options.isEmpty()) {
            var input = params.has("attribute_input")
                    ? enumValue(RegistryAttributes.Input.class, readString(params.get("attribute_input"), "attribute_input"))
                    : RegistryAttributes.Input.VALUE;
            options = RegistryAttributes.choices(input, DEFAULT_ABSOLUTE_ATTRIBUTE);
        }
        List<Shape> shapes = optionalList(json, "shapes", name -> enumValue(Shape.class, name));
        Magnitude magnitude = json.has("magnitude")
                ? Magnitude.read(readObject(json.get("magnitude"), "magnitude"), handler.continuousValue()) : null;
        double baseCost = nonnegative(json.get("base_cost"), "base_cost");
        Beneficial beneficial = Beneficial.read(json.get("beneficial"));
        Voice voice = json.has("voice") ? enumValue(Voice.class, readString(json.get("voice"), "voice")) : Voice.RELEASE;
        Category category = enumValue(Category.class, readString(json.get("category"), "category"));
        RealmPrice realmDefault = handler.realmPrice(kind);
        RealmPrice realmPrice = json.has("realm_price")
                ? enumValue(RealmPrice.class, readString(json.get("realm_price"), "realm_price")) : realmDefault;
        if (realmPrice != RealmPrice.NONE && realmPrice != realmDefault) {
            throw new IllegalArgumentException("realm_price can only be lowered to none for " + key(handler));
        }
        double opening = 0;
        double perSecond = 0;
        if (kind == Kind.PROCESS) {
            opening = nonnegative(json.get("opening_cost"), "opening_cost");
            perSecond = nonnegative(json.get("cost_per_second"), "cost_per_second");
        }
        else if (json.has("opening_cost") || json.has("cost_per_second")) {
            throw new IllegalArgumentException("Only a process has opening_cost or cost_per_second");
        }

        boolean batch = json.has("batch") && readBoolean(json.get("batch"), "batch");
        var definition = new OverwriteOperationDefinition(id, enabled, group, handler, kind, wave, targets,
                beneficial, baseCost, magnitude, options, shapes, params, voice, category, realmPrice, opening, perSecond, batch);
        definition.validate();
        return definition;
    }

    private static Target readTarget(Handler handler, String name) {
        if (!handler.worldEffect()) {
            return enumValue(Target.class, name);
        }
        if (!WORLD_EFFECT_TARGET.equalsIgnoreCase(name)) {
            throw new IllegalArgumentException(key(handler) + " needs the world_effect target");
        }
        // The client already uses WORLD for both area operations and world-effect rows.
        return Target.AREA;
    }

    private void validate() {
        if (wave < 2 && (targets.stream().anyMatch(Target::objectTarget)
                || (handler == Handler.POSITION && (options.contains("anchor") || options.contains("recall"))))) {
            throw new IllegalArgumentException("Object targets, anchor and recall require wave 2");
        }
        if ((handler == Handler.SEAL_ALL || handler == Handler.STAND_ERASE || handler == Handler.STAND_AWAKENING)
                && !targets.equals(List.of(Target.STAND))) {
            throw new IllegalArgumentException(key(handler) + " needs exactly the Stand target");
        }
        if ((handler == Handler.SEAL_ALL || handler == Handler.STAND_ERASE) && magnitude != null) {
            throw new IllegalArgumentException(key(handler) + " does not take a magnitude");
        }
        if (handler.worldEffect() && (category != Category.WORLD || magnitude != null)) {
            throw new IllegalArgumentException(key(handler) + " needs the world category and provider-defined parameters");
        }
        // The shipped descriptor covers all nonnegative int levels. The target Stand power supplies the gameplay cap.
        if (handler == Handler.STAND_AWAKENING && (magnitude == null || magnitude.max() > Integer.MAX_VALUE
                || magnitude.min() != Math.rint(magnitude.min()) || magnitude.max() != Math.rint(magnitude.max())
                || magnitude.step() != Math.rint(magnitude.step()))) {
            throw new IllegalArgumentException("Stand awakening needs a whole-number resolve level range");
        }
        if (!handler.matchesKind(kind, options)) {
            throw new IllegalArgumentException("Invalid kind or option for " + key(handler));
        }
        if (beneficial == Beneficial.BY_SIGN && handler != Handler.ATTRIBUTE && handler != Handler.EFFECT
                && handler != Handler.CURIOS_SLOTS && !handler.value()) {
            throw new IllegalArgumentException("beneficial by_sign needs an attribute, effect or value");
        }
        if (!shapes.isEmpty() && !targets.contains(Target.BLOCK)) {
            throw new IllegalArgumentException("Shapes require a block target");
        }
        boolean targetsDeadArea = targets.contains(Target.DEAD);
        if (handler == Handler.REVIVE && (!targetsDeadArea || targets.size() != 1)) {
            throw new IllegalArgumentException("Revive must target a dead record");
        }
        if (targetsDeadArea && handler != Handler.REVIVE && handler != Handler.RESTORE_TRUTH) {
            throw new IllegalArgumentException("Only revive and restore truth target dead-area records");
        }
        if (magnitude == null && switch (handler) {
            case HARM, ATTRIBUTE, EFFECT, NEGATE_FIELD, ITEM_ENCHANT, ITEM_DURABILITY, ITEM_UNBREAKABLE,
                    ITEM_NEVER_CONSUMED, SET_HEALTH, ATTR_SET,
                    SET_ABSORPTION, SET_FOOD, SET_SATURATION, SET_AIR, SET_XP, SET_FIRE, SET_FREEZE, TIME_FLOW,
                    INDIVIDUAL_TIME -> true;
            case HEAL -> !options.equals(List.of("full"));
            default -> false;
        }) {
            throw new IllegalArgumentException("Missing magnitude for " + key(handler));
        }
        if (magnitude != null && handler != Handler.ATTRIBUTE && handler != Handler.ATTR_SET
                && handler != Handler.CURIOS_SLOTS && handler != Handler.SET_XP && magnitude.min() < 0) {
            throw new IllegalArgumentException("Unexpected negative magnitude for " + key(handler));
        }

        Set<String> allowedParams = switch (handler) {
            case HEAL -> Set.of("full_restore");
            case ATTRIBUTE -> Set.of("attribute", "additional_attributes", "operation", "good_direction");
            case ATTR_SET -> Set.of("good_directions", "attribute_input");
            case EFFECT -> Set.of("effects");
            case WILL_FORBID -> Set.of("option_costs");
            case POSITION -> Set.of("throw_base_cost");
            case NEGATE_ATTACKS -> Set.of("hit_base_cost", "hit_damage_factor", "stand_user_factor");
            case NEGATE_FIELD -> Set.of("magnitudes");
            default -> Set.of();
        };
        onlyFields(params, allowedParams, "params");
        switch (handler) {
            case HEAL -> {
                if (params.has("full_restore") && readBoolean(params.get("full_restore"), "full_restore")
                        && !options.contains("full")) {
                    throw new IllegalArgumentException("Full restoration needs the full heal option");
                }
            }
            case ATTRIBUTE -> {
                List<ResourceLocation> attributes = attributes();
                if (new HashSet<>(attributes).size() != attributes.size()) {
                    throw new IllegalArgumentException("Duplicate attribute");
                }
                if (!ATTRIBUTE_OPERATIONS.contains(readString(params.get("operation"), "operation"))) {
                    throw new IllegalArgumentException("Unknown attribute operation");
                }
                if (beneficial == Beneficial.BY_SIGN || params.has("good_direction")) {
                    int direction = wholeNumber(params.get("good_direction"), "good_direction");
                    if (direction != 1 && direction != -1) {
                        throw new IllegalArgumentException("good_direction must be 1 or -1");
                    }
                }
            }
            case ATTR_SET -> {
                attributeInput();
                options.forEach(option -> resourceId(option, "attribute option"));
                if (params.has("good_directions")) {
                    var directions = readObject(params.get("good_directions"), "good_directions");
                    directions.entrySet().forEach(entry -> {
                        resourceId(entry.getKey(), "good_directions");
                        int direction = wholeNumber(entry.getValue(), "good_directions." + entry.getKey());
                        if (direction < -1 || direction > 1) {
                            throw new IllegalArgumentException("good_directions entries must be -1, 0, or 1");
                        }
                    });
                }
            }
            case EFFECT -> {
                if (magnitude.min() < 1 || magnitude.min() != Math.rint(magnitude.min())
                        || magnitude.max() != Math.rint(magnitude.max())
                        || magnitude.step() != Math.rint(magnitude.step())) {
                    throw new IllegalArgumentException("Effect levels must be positive whole numbers");
                }
                JsonObject effects = readObject(params.get("effects"), "effects");
                onlyFields(effects, Set.copyOf(options), "effects");
                for (String option : options) {
                    resourceId(option, "effect option");
                    JsonObject effect = readObject(effects.get(option), "effect " + option);
                    onlyFields(effect, Set.of("base_cost", "max_level", "beneficial"), "effect " + option);
                    nonnegative(effect.get("base_cost"), option + ".base_cost");
                    int maxLevel = wholeNumber(effect.get("max_level"), option + ".max_level");
                    if (maxLevel < magnitude.min() || maxLevel > magnitude.max()) {
                        throw new IllegalArgumentException("Effect level cap is outside magnitude bounds for " + option);
                    }
                    if (beneficial == Beneficial.BY_SIGN || effect.has("beneficial")) {
                        readBoolean(effect.get("beneficial"), option + ".beneficial");
                    }
                }
            }
            case WILL_FORBID -> {
                if (params.has("option_costs")) {
                    JsonObject costs = readObject(params.get("option_costs"), "option_costs");
                    onlyFields(costs, Set.copyOf(options), "option_costs");
                    costs.entrySet().forEach(entry -> nonnegative(entry.getValue(), "option_costs." + entry.getKey()));
                }
            }
            case NEGATE_FIELD -> {
                if (params.has("magnitudes")) {
                    JsonElement values = params.get("magnitudes");
                    if (!values.isJsonArray() || values.getAsJsonArray().isEmpty()) {
                        throw new IllegalArgumentException("Expected an array of negate-field magnitudes");
                    }
                    for (JsonElement value : values.getAsJsonArray()) {
                        if (!magnitude.accepts(number(value, "magnitudes"))) {
                            throw new IllegalArgumentException("Negate-field magnitude outside the definition");
                        }
                    }
                }
            }
            default -> {}
        }
        if (!defaultOption().isEmpty() || !handler.dynamicOptions()) {
            if (!acceptsParameters(defaultMagnitude(), defaultOption(), "")) {
                throw new IllegalArgumentException("Default parameters do not fit the operation");
            }
        }
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("enabled", enabled);
        json.addProperty("group", group);
        json.addProperty("handler", key(handler));
        json.addProperty("kind", key(kind));
        json.addProperty("wave", wave);
        json.addProperty("batch", batch);
        json.add("targets", writeList(targets.stream()
                .map(target -> handler.worldEffect() ? WORLD_EFFECT_TARGET : key(target)).toList()));
        json.add("beneficial", beneficial == Beneficial.BY_SIGN
                ? new JsonPrimitive("by_sign") : new JsonPrimitive(beneficial == Beneficial.YES));
        json.addProperty("base_cost", baseCost);
        if (magnitude != null) {
            json.add("magnitude", magnitude.toJson());
        }
        json.add("options", writeList(options));
        json.add("shapes", writeList(shapes.stream().map(OverwriteOperationDefinition::key).toList()));
        json.add("params", params.deepCopy());
        json.addProperty("voice", key(voice));
        json.addProperty("category", key(category));
        json.addProperty("realm_price", key(realmPrice));
        if (kind == Kind.PROCESS) {
            json.addProperty("opening_cost", openingCost);
            json.addProperty("cost_per_second", costPerSecond);
        }
        return json;
    }

    public enum Kind { EVENT, STATE, PROCESS }
    public enum Target {
        SELF, LIVING, MOB, PLAYER, STAND_USER, BLOCK, EMPTY, ITEM_ENTITY, HELD_ITEM, PROJECTILE, OBJECT, AREA, DEAD, STAND;

        private boolean objectTarget() {
            return switch (this) {
                case BLOCK, EMPTY, ITEM_ENTITY, HELD_ITEM, PROJECTILE, OBJECT -> true;
                default -> false;
            };
        }
    }
    public enum Category { LIVING, BLOCK, ITEM, FORM, WORLD }
    public enum RealmPrice { NONE, EVENT, BOUND }
    public enum Voice { RELEASE, ERASE, NEGATE, REVIVE }
    public enum Shape { SINGLE, VEIN, CUBE1, CUBE2, CUBE3 }

    public enum Beneficial {
        YES, NO, BY_SIGN;

        private static Beneficial read(JsonElement value) {
            if (value == null) {
                return NO;
            }
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
                return value.getAsBoolean() ? YES : NO;
            }
            if ("by_sign".equals(readString(value, "beneficial"))) {
                return BY_SIGN;
            }
            throw new IllegalArgumentException("Expected a boolean or by_sign for beneficial");
        }
    }

    public enum Handler {
        HARM, ERASE, FORM, HEAL, CLEANSE, PURGE, EFFECT, UNDYING, ATTRIBUTE, WILL_ALLY, WILL_PACIFY,
        WILL_ENRAGE, WILL_FORBID, WILL_STOP, POSITION, REVIVE, RECALL_STAND, SEAL_ABILITY, NEGATE_SELF,
        NEGATE_FIELD, RESTORE_TRUTH, BLOCK_PROPERTY, ITEM_REPAIR, ITEM_UNCURSE, ITEM_UNBREAKABLE, ITEM_ENCHANT,
        PROJECTILE, NEGATE_ATTACKS, SET_HEALTH, ATTR_SET, SET_ABSORPTION, SET_FOOD, SET_SATURATION,
        SET_AIR, SET_XP, SET_FIRE, SET_FREEZE, FIST_ERASE, INFUSION, NEGATE_TARGET,
        ITEM_DURABILITY, ITEM_AURA, ITEM_MEAL, ITEM_NEVER_CONSUMED, TIME_FLOW, SEAL_ALL, STAND_ERASE, STAND_AWAKENING,
        WORLD_EFFECT_CANCEL, WORLD_EFFECT_ALTER, CURIOS_SLOTS, GROWTH, INDIVIDUAL_TIME, CORPSE_INTERVENTION;

        public int firstWave() {
            return switch (this) {
                case FORM, SEAL_ABILITY, BLOCK_PROPERTY, ITEM_REPAIR, ITEM_UNCURSE, ITEM_UNBREAKABLE,
                        ITEM_ENCHANT, ITEM_DURABILITY, ITEM_AURA, ITEM_MEAL, ITEM_NEVER_CONSUMED,
                        PROJECTILE, NEGATE_ATTACKS, FIST_ERASE, TIME_FLOW -> 2;
                case SEAL_ALL, STAND_ERASE, STAND_AWAKENING, WORLD_EFFECT_CANCEL, WORLD_EFFECT_ALTER -> 4;
                default -> 1;
            };
        }

        public boolean will() {
            return switch (this) {
                case WILL_ALLY, WILL_PACIFY, WILL_ENRAGE, WILL_FORBID, WILL_STOP -> true;
                default -> false;
            };
        }

        public boolean value() {
            return switch (this) {
                case SET_HEALTH, ATTR_SET, SET_ABSORPTION, SET_FOOD, SET_SATURATION, SET_AIR, SET_XP,
                        SET_FIRE, SET_FREEZE -> true;
                default -> false;
            };
        }

        private boolean worldEffect() {
            return this == WORLD_EFFECT_CANCEL || this == WORLD_EFFECT_ALTER;
        }

        private boolean continuousValue() {
            return switch (this) {
                case SET_HEALTH, ATTR_SET, SET_ABSORPTION, SET_SATURATION, SET_FIRE, SET_FREEZE, TIME_FLOW -> true;
                default -> false;
            };
        }

        private boolean dynamicOptions() {
            return this == SEAL_ABILITY || this == ITEM_ENCHANT || this == ATTR_SET || this == CURIOS_SLOTS;
        }

        private boolean matchesKind(Kind kind, List<String> options) {
            return switch (this) {
                case HEAL -> kind == Kind.EVENT && Set.of("normal", "full").containsAll(options);
                case EFFECT -> kind == Kind.STATE && !options.isEmpty();
                case WILL_FORBID -> kind == Kind.STATE && !options.isEmpty() && WILL_OPTIONS.containsAll(options);
                case POSITION -> !options.isEmpty() && (kind == Kind.STATE ? options.equals(List.of("anchor"))
                        : kind == Kind.EVENT && Set.of("pull", "swap", "banish", "recall", "rewind", "momentum").containsAll(options));
                case PROJECTILE -> (kind == Kind.STATE && options.equals(List.of("stasis")))
                        || (kind == Kind.EVENT && options.equals(List.of("redirect")));
                case BLOCK_PROPERTY -> kind == Kind.STATE && !options.isEmpty() && Set.of("unbreakable", "fireproof", "no_fall", "stasis", "lock").containsAll(options);
                case SEAL_ABILITY, SEAL_ALL, STAND_ERASE, STAND_AWAKENING -> kind == Kind.STATE && options.isEmpty();
                case ITEM_ENCHANT -> kind == Kind.EVENT && options.isEmpty();
                case ATTR_SET -> kind == Kind.STATE && !options.isEmpty();
                case CURIOS_SLOTS, INDIVIDUAL_TIME, CORPSE_INTERVENTION -> kind == Kind.STATE;
                case GROWTH -> kind == Kind.EVENT && options.equals(List.of("adult", "baby"));
                case UNDYING, ATTRIBUTE, WILL_ALLY, WILL_PACIFY, WILL_ENRAGE, WILL_STOP, INFUSION ->
                        kind == Kind.STATE && options.isEmpty();
                case NEGATE_ATTACKS, FIST_ERASE -> kind == Kind.PROCESS && options.isEmpty();
                default -> kind == Kind.EVENT && options.isEmpty();
            };
        }

        private RealmPrice realmPrice(Kind kind) {
            return switch (this) {
                case ERASE, REVIVE, BLOCK_PROPERTY, ITEM_REPAIR, ITEM_UNCURSE, ITEM_UNBREAKABLE, ITEM_ENCHANT,
                        ITEM_DURABILITY, ITEM_AURA, ITEM_MEAL, ITEM_NEVER_CONSUMED, STAND_ERASE,
                        WORLD_EFFECT_CANCEL, WORLD_EFFECT_ALTER -> RealmPrice.NONE;
                case FORM -> RealmPrice.BOUND;
                default -> kind == Kind.STATE ? RealmPrice.BOUND : RealmPrice.EVENT;
            };
        }
    }

    public record Magnitude(double min, double max, double step, double defaultValue,
            double reference, double exponent, String unit) {
        public boolean accepts(double value) {
            return accepts(value, false);
        }

        private boolean accepts(double value, boolean continuous) {
            if (!Double.isFinite(value) || value < min || value > max) {
                return false;
            }
            if (continuous) {
                return true;
            }
            double steps = (value - min) / step;
            return Math.abs(steps - Math.rint(steps)) <= 1e-9;
        }

        private static Magnitude read(JsonObject json, boolean continuous) {
            onlyFields(json, MAGNITUDE_FIELDS, "magnitude");
            var magnitude = new Magnitude(number(json.get("min"), "min"), number(json.get("max"), "max"),
                    number(json.get("step"), "step"), number(json.get("default"), "default"),
                    number(json.get("reference"), "reference"), nonnegative(json.get("exponent"), "exponent"),
                    readString(json.get("unit"), "unit"));
            if (magnitude.min > magnitude.max || magnitude.step <= 0 || magnitude.reference <= 0
                    || !magnitude.accepts(magnitude.defaultValue, continuous)) {
                throw new IllegalArgumentException("Invalid magnitude range, step, reference or default");
            }
            return magnitude;
        }

        private JsonObject toJson() {
            JsonObject json = new JsonObject();
            json.addProperty("min", min);
            json.addProperty("max", max);
            json.addProperty("step", step);
            json.addProperty("default", defaultValue);
            json.addProperty("reference", reference);
            json.addProperty("exponent", exponent);
            json.addProperty("unit", unit);
            return json;
        }
    }

    static JsonObject readObject(JsonElement value, String field) {
        if (value == null || !value.isJsonObject()) {
            throw new IllegalArgumentException("Expected an object for " + field);
        }
        return value.getAsJsonObject();
    }

    static boolean readBoolean(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Expected a boolean for " + field);
        }
        return value.getAsBoolean();
    }

    private static String readString(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank()) {
            throw new IllegalArgumentException("Expected a nonempty string for " + field);
        }
        return value.getAsString();
    }

    private static double number(JsonElement value, String field) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !Double.isFinite(value.getAsDouble())) {
            throw new IllegalArgumentException("Expected a finite number for " + field);
        }
        return value.getAsDouble();
    }

    private static int wholeNumber(JsonElement value, String field) {
        number(value, field);
        try {
            return value.getAsBigDecimal().intValueExact();
        }
        catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Expected a whole number in range for " + field, ex);
        }
    }

    private static double nonnegative(JsonElement value, String field) {
        double result = number(value, field);
        if (result < 0) {
            throw new IllegalArgumentException("Expected a nonnegative number for " + field);
        }
        return result;
    }

    static void onlyFields(JsonObject value, Set<String> fields, String name) {
        for (String key : value.keySet()) {
            if (!fields.contains(key)) {
                throw new IllegalArgumentException("Unknown field " + name + "." + key);
            }
        }
    }

    private static <T> List<T> optionalList(JsonObject json, String field, Function<String, T> parser) {
        return json.has(field) ? readList(json.get(field), field, parser) : List.of();
    }

    private static <T> List<T> readList(JsonElement value, String field, Function<String, T> parser) {
        if (value == null || !value.isJsonArray()) {
            throw new IllegalArgumentException("Expected an array for " + field);
        }
        List<T> result = new ArrayList<>();
        for (JsonElement entry : value.getAsJsonArray()) {
            result.add(parser.apply(readString(entry, field)));
        }
        if (new HashSet<>(result).size() != result.size()) {
            throw new IllegalArgumentException("Duplicate entry in " + field);
        }
        return List.copyOf(result);
    }

    private static JsonArray writeList(List<String> list) {
        JsonArray array = new JsonArray();
        list.forEach(array::add);
        return array;
    }

    static ResourceLocation resourceId(String name, String field) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null || name.indexOf(':') <= 0 || id.getPath().isEmpty()) {
            throw new IllegalArgumentException("Invalid registry id in " + field + ": " + name);
        }
        return id;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String name) {
        try {
            return Enum.valueOf(type, name.toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " " + name, ex);
        }
    }

    public static String key(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
