package rotp.addons.twoh.overwrite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Items;

/**
 * Single-roll selection chances before loot functions, for ordinary tools and no luck. Of the conditions about the
 * situation (place, weather, state, who struck) each item gets those that suit it best.
 */
final class BaseLootChances {
    private static final int MAX_COMBINATIONS = 4096;
    private final DynamicOps<JsonElement> ops;
    private final Function<ResourceLocation, DataResult<JsonElement>> tables;
    private final Consumer<Supplier<String>> report;
    private final Map<ResourceLocation, Drops> known = new HashMap<>();
    private final Set<ResourceLocation> open = new HashSet<>();

    /** @param tables gives the empty table for an id that is not there */
    BaseLootChances(DynamicOps<JsonElement> ops, Function<ResourceLocation, DataResult<JsonElement>> tables,
            Consumer<Supplier<String>> report) {
        this.ops = ops;
        this.tables = tables;
        this.report = report;
    }

    /**
     * @param equipment a mob's loadout, not a roll of drops for the player
     * @param all       the best chance of each item over the pools
     * @param plain     the same over the pools that hold nothing but weighted items
     */
    record Drops(boolean equipment, Map<ResourceLocation, Double> all, Map<ResourceLocation, Double> plain) {
        private static final Drops NONE = new Drops(false, Map.of(), Map.of());
    }

    Drops of(ResourceLocation id) {
        var before = known.get(id);
        if (before != null) return before;
        // A table within itself ends here. The game forbids it, so what the loop leaves out is not looked for.
        if (!open.add(id)) return Drops.NONE;
        try {
            var written = tables.apply(id);
            written.error().ifPresent(error -> report.accept(() -> id + ": " + error.message()));
            var drops = written.result().filter(JsonElement::isJsonObject)
                    .map(table -> read(table.getAsJsonObject(), id)).orElse(Drops.NONE);
            known.put(id, drops);
            return drops;
        } finally {
            open.remove(id);
        }
    }

    private Drops read(JsonObject table, ResourceLocation id) {
        boolean equipment = "minecraft:equipment".equals(GsonHelper.getAsString(table, "type", ""));
        if (!table.has("pools") || !table.get("pools").isJsonArray()) return new Drops(equipment, Map.of(), Map.of());
        var all = new TreeMap<ResourceLocation, Double>();
        var plain = new TreeMap<ResourceLocation, Double>();
        int index = 0;
        for (var element : table.getAsJsonArray("pools")) {
            int number = index++;
            try {
                var json = element.getAsJsonObject();
                var pool = new Pool(json, id);
                var chances = pool.best();
                chances.forEach((item, chance) -> all.merge(item, chance, Math::max));
                if (isPlain(json)) chances.forEach((item, chance) -> plain.merge(item, chance, Math::max));
                pool.unread.forEach(part -> report.accept(() -> id + ": pool " + number + ": cannot read "
                        + GsonHelper.getAsString(part, part.has("condition") ? "condition" : "type")));
            } catch (RuntimeException problem) {
                report.accept(() -> id + ": pool " + number + ": " + problem.getMessage());
            }
        }
        return new Drops(equipment, Map.copyOf(all), Map.copyOf(plain));
    }

    private static boolean isPlain(JsonObject pool) {
        if (!conditions(pool).isEmpty()) return false;
        for (var element : children(pool)) {
            var entry = element.getAsJsonObject();
            String type = GsonHelper.getAsString(entry, "type");
            if (!type.equals("minecraft:item") && !type.equals("minecraft:empty") || !conditions(entry).isEmpty()
                    || GsonHelper.getAsInt(entry, "quality", 0) != 0) return false;
        }
        return true;
    }

    private static JsonArray conditions(JsonObject owner) {
        return owner.has("conditions") ? owner.getAsJsonArray("conditions") : new JsonArray();
    }

    /** The entries of a pool or of an entry made of others; empty for one that is drawn itself. */
    private static JsonArray children(JsonObject owner) {
        return !owner.has("type") ? GsonHelper.getAsJsonArray(owner, "entries")
                : isComposite(owner) ? GsonHelper.getAsJsonArray(owner, "children") : new JsonArray();
    }

    private static boolean isComposite(JsonObject entry) {
        return switch (GsonHelper.getAsString(entry, "type")) {
            case "minecraft:alternatives", "minecraft:group", "minecraft:sequence" -> true;
            default -> false;
        };
    }

    private static boolean isSituation(String condition) {
        return switch (condition) {
            case "minecraft:survives_explosion", "minecraft:random_chance", "minecraft:random_chance_with_enchanted_bonus",
                    "minecraft:table_bonus", "minecraft:match_tool", "neoforge:can_item_perform_ability",
                    "minecraft:inverted", "minecraft:all_of", "minecraft:any_of", "minecraft:reference" -> false;
            // A mod's own condition may hide a chance or something that comes once.
            default -> condition.startsWith("minecraft:") || condition.startsWith("neoforge:");
        };
    }

    /** @param gives the chance of each item once this is drawn */
    private record Draw(int weight, Map<ResourceLocation, Double> gives) {}

    /** What one entry may add to the draw. @param ran whether the entry counts as run for the one around it */
    private record Outcome(double chance, boolean ran, List<Draw> draws) {}

    private record Wish(JsonElement condition, boolean wanted) {}

    private final class Pool {
        private final JsonObject json;
        private final ResourceLocation table;
        private final Set<JsonObject> unread = new LinkedHashSet<>();
        private Set<JsonElement> given = Set.of();

        private Pool(JsonObject json, ResourceLocation table) {
            this.json = json;
            this.table = table;
        }

        private Map<ResourceLocation, Double> best() {
            if (!hasSituation(json)) return chances();
            var arrangements = new LinkedHashSet<Set<JsonElement>>();
            arrange(new ArrayList<>(List.of(json)), arrangements);
            var best = new TreeMap<ResourceLocation, Double>();
            for (var arrangement : arrangements) {
                given = arrangement;
                chances().forEach((item, chance) -> best.merge(item, chance, Math::max));
            }
            return best;
        }

        private boolean hasSituation(JsonObject owner) {
            for (var condition : conditions(owner)) {
                if (holdsSituation(condition)) return true;
            }
            for (var child : children(owner)) {
                if (hasSituation(child.getAsJsonObject())) return true;
            }
            return false;
        }

        private boolean holdsSituation(JsonElement condition) {
            for (var part : parts(condition)) {
                if (holdsSituation(part)) return true;
            }
            return condition.isJsonObject() && isSituation(GsonHelper.getAsString(condition.getAsJsonObject(), "condition"));
        }

        private static List<JsonElement> parts(JsonElement condition) {
            if (condition.isJsonArray()) return condition.getAsJsonArray().asList();
            var test = condition.getAsJsonObject();
            return switch (GsonHelper.getAsString(test, "condition")) {
                case "minecraft:inverted" -> List.of(test.get("term"));
                case "minecraft:all_of", "minecraft:any_of" -> GsonHelper.getAsJsonArray(test, "terms").asList();
                default -> List.of();
            };
        }

        /** For each entry that is drawn, the situations that suit it. @param path from the pool to where this stands */
        private void arrange(List<JsonObject> path, Set<Set<JsonElement>> found) {
            var owner = path.getLast();
            if (owner != json && !isComposite(owner)) {
                found.add(arrangement(path));
                return;
            }
            for (var child : children(owner)) {
                path.add(child.getAsJsonObject());
                arrange(path, found);
                path.removeLast();
            }
        }

        private Set<JsonElement> arrangement(List<JsonObject> path) {
            var wishes = new HashMap<JsonElement, Boolean>();
            settle(path.stream().map(owner -> new Wish(conditions(owner), true)).toList(), wishes);
            // What the entry itself needs stands. Beside it the earlier steps of a sequence have to run and nothing else.
            var steps = new ArrayList<Wish>();
            var others = new ArrayList<Wish>();
            for (int i = 0; i + 1 < path.size(); i++) {
                var owner = path.get(i);
                boolean sequence = owner != json && GsonHelper.getAsString(owner, "type").equals("minecraft:sequence");
                boolean before = true;
                for (var sibling : children(owner)) {
                    if (sibling == path.get(i + 1)) {
                        before = false;
                    } else {
                        demand(sibling.getAsJsonObject(), sequence && before, sequence && before ? steps : others);
                    }
                }
            }
            settle(steps, wishes);
            settle(others, wishes);
            return wishes.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).collect(Collectors.toSet());
        }

        private void demand(JsonObject entry, boolean runs, List<Wish> wishes) {
            if (!conditions(entry).isEmpty()) wishes.add(new Wish(conditions(entry), runs));
            for (var child : children(entry)) demand(child.getAsJsonObject(), runs, wishes);
        }

        /** The first word on a situation stands, and what has to be so comes before what only one of several has to be. */
        private void settle(List<Wish> wanted, Map<JsonElement, Boolean> wishes) {
            var needed = new ArrayDeque<>(wanted);
            var either = new ArrayDeque<Wish>();
            while (!needed.isEmpty() || !either.isEmpty()) {
                boolean one = needed.isEmpty();
                var wish = one ? either.remove() : needed.remove();
                var condition = wish.condition();
                String type = condition.isJsonArray() ? "minecraft:all_of"
                        : GsonHelper.getAsString(condition.getAsJsonObject(), "condition");
                if (isSituation(type)) {
                    wishes.putIfAbsent(condition, wish.wanted());
                    continue;
                }
                boolean wants = type.equals("minecraft:inverted") != wish.wanted();
                boolean choice = type.equals("minecraft:any_of") == wish.wanted() && !type.equals("minecraft:inverted");
                if (choice && !one) {
                    either.add(wish);
                } else {
                    parts(condition).forEach(part -> needed.add(new Wish(part, wants)));
                }
            }
        }

        private Map<ResourceLocation, Double> chances() {
            double poolChance = all(conditions(json), true);
            var entries = new ArrayList<List<Outcome>>();
            int combinations = 1;
            for (var entry : children(json)) {
                var outcomes = expand(entry.getAsJsonObject());
                if (outcomes.size() > MAX_COMBINATIONS / combinations) {
                    throw new IllegalArgumentException("too many conditional weight combinations");
                }
                combinations *= outcomes.size();
                entries.add(outcomes);
            }

            // LootPool expands each entry before drawing from the weights of the successful entries.
            var result = new TreeMap<ResourceLocation, Double>();
            for (int roll = 0; roll < combinations; roll++) {
                int remaining = roll;
                double chance = poolChance;
                long total = 0;
                var weights = new TreeMap<ResourceLocation, Double>();
                for (var outcomes : entries) {
                    var outcome = outcomes.get(remaining % outcomes.size());
                    remaining /= outcomes.size();
                    chance *= outcome.chance();
                    for (var draw : outcome.draws()) {
                        total += draw.weight();
                        draw.gives().forEach((item, inside) -> weights.merge(item, draw.weight() * inside, Double::sum));
                    }
                }
                if (total > 0 && chance > 0) {
                    for (var weight : weights.entrySet()) {
                        result.merge(weight.getKey(), chance * weight.getValue() / total, Double::sum);
                    }
                }
            }
            return result;
        }

        /** Every way this entry can come out, with chances that add up to 1. A failed condition takes the entry out of the draw. */
        private List<Outcome> expand(JsonObject entry) {
            double passed = all(conditions(entry), true);
            var outcomes = new ArrayList<Outcome>();
            if (passed > 0) {
                if (isComposite(entry)) {
                    compose(entry, passed, outcomes);
                } else {
                    outcomes.add(new Outcome(passed, true, draws(entry)));
                }
            }
            double failed = 1 - passed;
            if (failed > 0) {
                if (!outcomes.isEmpty() && !outcomes.getLast().ran() && outcomes.getLast().draws().isEmpty()) {
                    failed += outcomes.removeLast().chance();
                }
                outcomes.add(new Outcome(failed, false, List.of()));
            }
            return outcomes;
        }

        private void compose(JsonObject entry, double passed, List<Outcome> outcomes) {
            String type = GsonHelper.getAsString(entry, "type");
            var children = children(entry);
            boolean alternatives = type.equals("minecraft:alternatives");
            // The game puts a single child in the place of the entry around it.
            boolean goesOn = type.equals("minecraft:group") && children.size() != 1;
            var under = List.of(new Outcome(passed, !alternatives, List.of()));
            for (var child : children) {
                var next = new ArrayList<Outcome>();
                for (var before : under) {
                    for (var outcome : expand(child.getAsJsonObject())) {
                        var draws = new ArrayList<>(before.draws());
                        draws.addAll(outcome.draws());
                        var both = new Outcome(before.chance() * outcome.chance(), goesOn || outcome.ran(), draws);
                        (goesOn || outcome.ran() != alternatives ? next : outcomes).add(both);
                    }
                }
                if (next.size() + outcomes.size() > MAX_COMBINATIONS) {
                    throw new IllegalArgumentException("too many conditional weight combinations");
                }
                under = next;
            }
            outcomes.addAll(under);
        }

        private List<Draw> draws(JsonObject entry) {
            int weight = GsonHelper.getAsInt(entry, "weight", 1);
            if (weight <= 0) return List.of();
            return switch (GsonHelper.getAsString(entry, "type")) {
                case "minecraft:item" -> List.of(new Draw(weight,
                        Map.of(ResourceLocation.parse(GsonHelper.getAsString(entry, "name")), 1.0)));
                case "minecraft:tag" -> {
                    var items = new TreeMap<ResourceLocation, Double>();
                    var tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(GsonHelper.getAsString(entry, "name")));
                    BuiltInRegistries.ITEM.getTagOrEmpty(tag).forEach(item -> items.put(item.unwrapKey().orElseThrow().location(), 1.0));
                    yield GsonHelper.getAsBoolean(entry, "expand")
                            ? items.keySet().stream().map(item -> new Draw(weight, Map.of(item, 1.0))).toList()
                            : List.of(new Draw(weight, items));
                }
                case "minecraft:loot_table" -> {
                    var value = entry.get("value");
                    yield List.of(new Draw(weight, value.isJsonObject() ? read(value.getAsJsonObject(), table).all()
                            : of(ResourceLocation.parse(value.getAsString())).all()));
                }
                case "minecraft:empty", "minecraft:dynamic" -> List.of(new Draw(weight, Map.of()));
                default -> {
                    unread.add(entry);
                    yield List.of(new Draw(weight, Map.of()));
                }
            };
        }

        /** The chance that all of these, or not all of them, are met. */
        private double all(JsonArray terms, boolean wanted) {
            return terms(terms, wanted, wanted);
        }

        private double terms(JsonArray terms, boolean every, boolean wanted) {
            double chance = every ? 1 : 0;
            for (var term : terms) {
                double next = condition(term, wanted);
                chance = every ? chance * next : chance + (1 - chance) * next;
            }
            return chance;
        }

        /** The chance that this comes out as wanted; 0 either way for what cannot be read, so that nothing is priced by it. */
        private double condition(JsonElement element, boolean wanted) {
            if (element.isJsonArray()) return all(element.getAsJsonArray(), wanted);
            var test = element.getAsJsonObject();
            String type = GsonHelper.getAsString(test, "condition");
            if (isSituation(type)) return given.contains(element) == wanted ? 1 : 0;
            double chance;
            switch (type) {
                case "minecraft:inverted" -> {
                    return condition(test.get("term"), !wanted);
                }
                case "minecraft:all_of" -> {
                    return all(GsonHelper.getAsJsonArray(test, "terms"), wanted);
                }
                case "minecraft:any_of" -> {
                    return terms(GsonHelper.getAsJsonArray(test, "terms"), !wanted, wanted);
                }
                case "minecraft:survives_explosion" -> chance = 1;
                case "minecraft:random_chance" -> chance = probability(test.get("chance"));
                case "minecraft:random_chance_with_enchanted_bonus" -> chance = probability(test.get("unenchanted_chance"));
                case "minecraft:table_bonus" -> chance = probability(GsonHelper.getAsJsonArray(test, "chances").get(0));
                case "minecraft:match_tool" -> chance = !test.has("predicate") || ItemPredicate.CODEC.parse(ops, test.get("predicate"))
                        .getOrThrow(IllegalArgumentException::new).test(Items.IRON_PICKAXE.getDefaultInstance()) ? 1 : 0;
                case "neoforge:can_item_perform_ability" -> chance = GsonHelper.getAsString(test, "ability").equals("shears_dig") ? 0 : -1;
                default -> chance = -1;
            }
            if (chance < 0) {
                unread.add(test);
                return 0;
            }
            return wanted ? chance : 1 - chance;
        }

        /** Below 0 when it is no plain number between 0 and 1. */
        private static double probability(JsonElement value) {
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return -1;
            double chance = value.getAsDouble();
            return chance >= 0 && chance <= 1 ? chance : -1;
        }
    }
}
