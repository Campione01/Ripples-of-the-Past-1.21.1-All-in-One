package rotp.addons.twoh.overwrite.conversion.species;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

final class SpeciesSchema {
    static final Map<String, Map<String, Value>> TRAITS = types("""
            flight mode:flight_mode
            slow_fall
            water_breathing
            aquatic swim:factor land:factor
            fire_immunity
            fall_immunity
            freeze_immunity
            fall_reduce amount:damage
            powder_snow_walk
            lava_walk speed_bonus:damage
            climb_walls invalid_blocks:selectors
            cobweb_free
            effect effect:id amplifier:amplifier
            effect_immunity effects:ids
            undead
            arthropod
            attack damage:damage
            attack_effect effect:id duration:ticks amplifier:amplifier
            thorns amount:damage
            damage_modifier damage_tag:selector multiplier:factor
            projectile_deflect
            projectile_dodge_teleport distance:range
            immune_to blocks:selectors
            jump_boost amplifier:amplifier
            shell armor:damage
            roll_up factor:factor
            charged_by_lightning
            snow_trail
            sinks
            """);

    static final Map<String, Map<String, Value>> WEAKNESSES = types("""
            sun_burn seconds:short_ticks
            water_damage amount:damage
            dries_out ticks:ticks
            needs_air
            land_slow multiplier:factor
            heat_damage
            freeze_extra multiplier:factor
            cold_slow
            lightning_lethal
            hamon
            fears_cats radius:range
            fears_wolves radius:range
            """);

    static final Map<String, Map<String, Value>> ABILITIES = types("""
            explode radius:range charged_radius:range fire:bool fuse:ticks grief:bool
            shoot_projectile projectile:id count:count interval:ticks spread:damage power:damage explosion_power:damage potion:id needs_target:bool
            teleport mode:teleport_mode distance:range
            summon_fangs line_count:count circle:bool warmup:ticks
            beam lock_ticks:ticks range:range damage:damage
            sonic_boom range:range damage:damage knockback_h:damage knockback_v:damage
            area_effect effect:id amplifier:amplifier duration:ticks radius:range targets:selectors
            roar radius:range damage:damage knockback:damage exclude:selectors
            ram knockback:damage lift:damage damage:damage runup:ticks
            toss knockback:damage lift:damage damage:damage runup:ticks
            leap up:damage forward:damage ticks:ticks
            dash up:damage forward:damage ticks:ticks
            self_effect effects:ids duration:ticks
            play_dead effect:id duration:ticks hp_below:fraction
            clear_effects
            saturate food:count saturation:damage
            lay_item item:id count:count loot:id
            dig item:id count:count loot:id
            graze heal:damage
            ink radius:range blindness:ticks self_speed:ticks
            puff duration:ticks effect:id
            tongue range:range targets:selectors
            call_friends radius:range
            infect
            """);
    private static final Set<String> FILE_FIELDS = Set.of("entities", "replace", "traits", "weaknesses", "relations", "abilities");
    private static final Set<String> RELATION_FIELDS = Set.of("allies", "hostile_to_him", "flee_from_him");

    private SpeciesSchema() {}

    record Rule(List<String> selectors, boolean replace, Map<String, SpeciesEntry> traits,
            Map<String, SpeciesEntry> weaknesses, SpeciesRelations relations, Map<AbilitySlot, SpeciesAbility> abilities) {}

    static Rule parse(ResourceLocation path, JsonObject json) {
        onlyFields(json, FILE_FIELDS);
        List<String> selectors;
        if (json.has("entities")) {
            selectors = array(json.get("entities"), Value.SELECTOR);
            require(!selectors.isEmpty(), "entities cannot be empty");
        } else {
            String name = path.getPath();
            int slash = name.indexOf('/');
            require(slash > 0 && slash < name.length() - 1, "missing entity namespace/path");
            selectors = List.of(id(name.substring(0, slash) + ":" + name.substring(slash + 1)));
        }
        boolean replace = json.has("replace") && bool(json.get("replace"));
        return new Rule(selectors, replace, entries(json.get("traits"), TRAITS),
                entries(json.get("weaknesses"), WEAKNESSES), relations(json.get("relations")), abilities(json.get("abilities")));
    }

    private static Map<String, SpeciesEntry> entries(JsonElement input, Map<String, Map<String, Value>> schema) {
        var values = new LinkedHashMap<String, SpeciesEntry>();
        for (JsonElement element : rows(input)) {
            SpeciesEntry entry = entry(object(element), schema);
            require(values.putIfAbsent(entry.type(), entry) == null, "duplicate type: " + entry.type());
        }
        return Map.copyOf(values);
    }

    private static Map<AbilitySlot, SpeciesAbility> abilities(JsonElement input) {
        var values = new EnumMap<AbilitySlot, SpeciesAbility>(AbilitySlot.class);
        for (JsonElement element : rows(input)) {
            var row = object(element).deepCopy();
            String slot = string(row.remove("slot"));
            require(slot.equals("primary") || slot.equals("secondary"), "invalid slot: " + slot);
            int cooldown = (int) number(row.remove("cooldown"), 0, 72000, true);
            SpeciesEntry entry = entry(row, ABILITIES);
            AbilitySlot key = AbilitySlot.valueOf(slot.toUpperCase(Locale.ROOT));
            require(values.putIfAbsent(key, new SpeciesAbility(cooldown, entry)) == null, "duplicate slot: " + slot);
        }
        return Map.copyOf(values);
    }

    static SpeciesEntry readTrait(JsonObject row) {
        return entry(row, TRAITS);
    }

    private static SpeciesEntry entry(JsonObject row, Map<String, Map<String, Value>> schema) {
        String type = string(row.get("type"));
        var fields = schema.get(type);
        require(fields != null, "unsupported type: " + type);
        var parameters = row.deepCopy();
        parameters.remove("type");
        for (var field : parameters.entrySet()) {
            Value validator = fields.get(field.getKey());
            require(validator != null, "unsupported " + type + " parameter: " + field.getKey());
            validator.check(field.getValue());
        }
        for (var required : switch (type) {
            case "effect", "attack_effect" -> List.of("effect");
            case "effect_immunity" -> List.of("effects");
            case "attack" -> List.of("damage");
            case "immune_to" -> List.of("blocks");
            case "damage_modifier" -> List.of("damage_tag", "multiplier");
            case "shoot_projectile" -> List.of("projectile");
            default -> List.<String>of();
        }) {
            require(parameters.has(required), type + " requires " + required);
        }
        if (type.equals("shoot_projectile")) {
            String projectile = parameters.get("projectile").getAsString();
            require(Set.of("minecraft:small_fireball", "minecraft:fireball", "minecraft:wither_skull",
                    "minecraft:dragon_fireball", "minecraft:snowball", "minecraft:llama_spit", "minecraft:shulker_bullet",
                    "minecraft:wind_charge", "minecraft:breeze_wind_charge", "minecraft:arrow", "minecraft:potion")
                    .contains(projectile), "unsupported morph projectile: " + projectile);
        }
        require(parameters.toString().length() <= 3072, "species parameters are too large");
        return new SpeciesEntry(type, parameters);
    }

    private static SpeciesRelations relations(JsonElement element) {
        if (element == null) {
            return SpeciesRelations.EMPTY;
        }
        var json = object(element);
        onlyFields(json, RELATION_FIELDS);
        return new SpeciesRelations(array(json.get("allies"), Value.SELECTOR),
                array(json.get("hostile_to_him"), Value.SELECTOR), array(json.get("flee_from_him"), Value.SELECTOR));
    }

    private static List<String> array(JsonElement element, Value value) {
        var values = new ArrayList<String>();
        for (JsonElement row : rows(element)) {
            value.check(row);
            values.add(row.getAsString());
        }
        return List.copyOf(values);
    }

    private static List<JsonElement> rows(JsonElement element) {
        if (element == null) {
            return List.of();
        }
        require(element.isJsonArray() && element.getAsJsonArray().size() <= 256, "expected a bounded array");
        return element.getAsJsonArray().asList();
    }

    private static JsonObject object(JsonElement element) {
        require(element != null && element.isJsonObject(), "expected an object");
        return element.getAsJsonObject();
    }

    private static void onlyFields(JsonObject object, Set<String> fields) {
        for (String key : object.keySet()) require(fields.contains(key), "unknown field: " + key);
    }

    private static Map<String, Map<String, Value>> types(String definition) {
        var types = new LinkedHashMap<String, Map<String, Value>>();
        definition.lines().filter(line -> !line.isBlank()).forEach(line -> {
            String[] words = line.strip().split(" ");
            var options = new LinkedHashMap<String, Value>();
            for (int i = 1; i < words.length; i++) {
                String[] field = words[i].split(":");
                options.put(field[0], Value.valueOf(field[1].toUpperCase(Locale.ROOT)));
            }
            types.put(words[0], Map.copyOf(options));
        });
        return Map.copyOf(types);
    }

    private enum Value {
        ID, IDS, SELECTOR, SELECTORS, BOOL, TICKS, SHORT_TICKS, COUNT, AMPLIFIER, DAMAGE, RANGE, FACTOR,
        FRACTION, FLIGHT_MODE, TELEPORT_MODE;

        void check(JsonElement value) {
            switch (this) {
                case ID -> id(string(value));
                case IDS -> array(value, ID);
                case SELECTOR -> {
                    String text = string(value);
                    id(text.startsWith("#") ? text.substring(1) : text);
                }
                case SELECTORS -> array(value, SELECTOR);
                case BOOL -> bool(value);
                case TICKS -> number(value, 0, 72000, true);
                case SHORT_TICKS -> number(value, 0, 120, true);
                case COUNT -> number(value, 1, 64, true);
                case AMPLIFIER -> number(value, 0, 255, true);
                case DAMAGE -> number(value, 0, 2048, false);
                case RANGE -> number(value, 0, 128, false);
                case FACTOR -> number(value, 0, 32, false);
                case FRACTION -> number(value, 0, 1, false);
                case FLIGHT_MODE -> require(Set.of("free", "glide_flap").contains(string(value)), "invalid flight mode");
                case TELEPORT_MODE -> require(Set.of("look", "random").contains(string(value)), "invalid teleport mode");
            }
        }
    }

    private static String string(JsonElement element) {
        require(element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString(), "expected a string");
        return element.getAsString();
    }

    private static String id(String value) {
        require(value.contains(":") && ResourceLocation.tryParse(value) != null, "invalid namespaced id: " + value);
        return value;
    }

    private static boolean bool(JsonElement element) {
        require(element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean(), "expected a boolean");
        return element.getAsBoolean();
    }

    private static double number(JsonElement value, double min, double max, boolean integral) {
        require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), "expected a number");
        double number = value.getAsDouble();
        require(Double.isFinite(number) && number >= min && number <= max
                && (!integral || number == Math.rint(number)), "number outside the allowed range");
        return number;
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
}
