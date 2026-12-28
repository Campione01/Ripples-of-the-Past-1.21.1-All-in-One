package rotp.addons.twoh.overwrite;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;

public final class OverwriteScarcity {
    private static final FileToIdConverter FILES = FileToIdConverter.json("rotp_twoh/scarcity");
    private static final int MAX_RECIPE_PASSES = 32;
    private static final Comparator<ResourceLocation> IDS = ResourceLocation::compareNamespaced;
    private static final Comparator<Rule> RULES = Comparator.comparing((Rule rule) -> !rule.tag())
            .thenComparingInt(Rule::packOrder).thenComparing(Rule::file, IDS).thenComparing(Rule::key, IDS);

    private OverwriteScarcity() {}

    public enum Layer { OVERRIDE, RECIPE, INTRINSIC, WORLDGEN, LOOT }

    public record Sources(Map<ResourceLocation, Double> oreBlocks, Map<ResourceLocation, Double> oreItems,
                          Map<ResourceLocation, Double> lootItems) {
        private static final Sources EMPTY = new Sources(Map.of(), Map.of(), Map.of());

        public Sources {
            oreBlocks = Map.copyOf(oreBlocks);
            oreItems = Map.copyOf(oreItems);
            if (!(lootItems instanceof OverwriteLootScarcity.Prices)) lootItems = Map.copyOf(lootItems);
        }
    }

    public record Value(double value, Layer layer) {}

    public record Snapshot(Map<ResourceLocation, Value> blocks, Map<ResourceLocation, Value> items) {
        public Snapshot {
            blocks = orderedCopy(blocks);
            items = orderedCopy(items);
        }

        public Value block(Block block) {
            return blocks.get(BuiltInRegistries.BLOCK.getKey(block));
        }

        public Value item(Item item) {
            return items.get(BuiltInRegistries.ITEM.getKey(item));
        }

        private static Map<ResourceLocation, Value> orderedCopy(Map<ResourceLocation, Value> values) {
            var ordered = new TreeMap<ResourceLocation, Value>(IDS);
            ordered.putAll(values);
            return Collections.unmodifiableMap(ordered);
        }
    }

    /**
     * Build after the server's recipe manager and registry tags are bound. Extra source ids affect the
     * intrinsic obtainability factor; this builder assigns values only from overrides, recipes and intrinsic data.
     */
    public static Snapshot build(ResourceManager resources, Collection<RecipeHolder<?>> recipes,
            HolderLookup.Provider registries, OverwriteTuning tuning, Set<ResourceLocation> obtainableOutsideRecipes,
            Consumer<Supplier<String>> reportError) {
        return build(resources, recipes, registries, tuning, obtainableOutsideRecipes, Sources.EMPTY, reportError);
    }

    public static Snapshot build(ResourceManager resources, Collection<RecipeHolder<?>> recipes,
            HolderLookup.Provider registries, OverwriteTuning tuning, Set<ResourceLocation> obtainableOutsideRecipes,
            Sources sources, Consumer<Supplier<String>> reportError) {
        return build(Rules.read(resources, reportError), ScarcityRecipe.of(recipes, registries, reportError), tuning,
                obtainableOutsideRecipes, sources);
    }

    /** @param recipes in the order of their ids */
    public static Snapshot build(Rules files, List<ScarcityRecipe> recipes, OverwriteTuning tuning,
            Set<ResourceLocation> obtainableOutsideRecipes, Sources sources) {
        return prepare(files, tuning, obtainableOutsideRecipes, sources).build(recipes);
    }

    /** Bind tags and read item and block hooks before handing numeric inputs to the worker. */
    public static Inputs prepare(Rules files, OverwriteTuning tuning, Set<ResourceLocation> obtainableOutsideRecipes,
            Sources sources) {
        return prepare(files, tuning, obtainableOutsideRecipes, sources, Runnable::run);
    }

    public static Inputs prepare(Rules files, OverwriteTuning tuning, Set<ResourceLocation> obtainableOutsideRecipes,
            Sources sources, Consumer<Runnable> steps) {
        var rules = files.rules;
        var blockRules = matchingRules(BuiltInRegistries.BLOCK, rules);
        var itemRules = matchingRules(BuiltInRegistries.ITEM, rules);
        var blockItems = new HashMap<ResourceLocation, ResourceLocation>();
        var defaultBlocks = new HashMap<ResourceLocation, Block>();
        BuiltInRegistries.BLOCK.keySet().stream().sorted(IDS).forEach(blockId -> steps.accept(() -> {
            var block = BuiltInRegistries.BLOCK.get(blockId);
            var item = block.asItem();
            if (item == Items.AIR) {
                return;
            }
            var itemId = BuiltInRegistries.ITEM.getKey(item);
            blockItems.put(blockId, itemId);
            if (item instanceof BlockItem blockItem && blockItem.getBlock() == block) {
                defaultBlocks.put(itemId, block);
            } else {
                defaultBlocks.putIfAbsent(itemId, block);
            }
            var blockRule = blockRules.get(blockId);
            if (blockRule != null) {
                itemRules.merge(itemId, blockRule, OverwriteScarcity::preferred);
            }
        }));

        var conversions = WorldConversions.sources(steps);
        var traits = new HashMap<ResourceLocation, Intrinsic>();
        BuiltInRegistries.ITEM.keySet().forEach(id -> steps.accept(() -> {
            if (!itemRules.containsKey(id) && !sources.oreItems().containsKey(id)
                    && (obtainableOutsideRecipes.contains(id) || sources.lootItems().get(id) == null)) {
                traits.put(id, intrinsic(BuiltInRegistries.ITEM.get(id), defaultBlocks.get(id)));
            }
        }));
        return new Inputs(tuning, obtainableOutsideRecipes, sources, blockRules, itemRules, blockItems, conversions, traits);
    }

    public record Inputs(OverwriteTuning tuning, Set<ResourceLocation> natural, Sources sources,
            Map<ResourceLocation, Rule> blockRules, Map<ResourceLocation, Rule> itemRules,
            Map<ResourceLocation, ResourceLocation> blockItems, Map<ResourceLocation, ResourceLocation> conversions,
            Map<ResourceLocation, Intrinsic> traits) {
        public Snapshot build(List<ScarcityRecipe> recipes) {
            var graph = graph(this, recipes);
            resolveRecipes(graph.recipes(), graph.overridden(), graph.known(), graph.seeds(), graph.entityDrops(),
                    graph.cost(), graph.passes());
            return finish(this, graph);
        }
    }

    record Graph(List<RecipeCost> recipes, Set<ResourceLocation> overridden, Map<ResourceLocation, Value> known,
            Map<ResourceLocation, Value> seeds, Map<ResourceLocation, Value> entityDrops, OverwriteCost cost,
            int passes, Map<ResourceLocation, Value> fallback) {}

    static Graph graph(Inputs data, List<ScarcityRecipe> recipes) {
        var cost = new OverwriteCost(data.tuning());
        var inputs = priced(recipes);
        var conversions = data.conversions();
        var sources = data.sources();
        var itemRules = data.itemRules();
        // The in-world operation transfers a block one for one, including through multiple
        // weathering stages. An explicit override or genuine deposit still takes precedence.
        inputs.removeIf(recipe -> conversions.containsKey(recipe.output()));
        conversions.forEach((target, source) -> inputs.add(new RecipeCost(target, 1, List.of(List.of(source)))));
        var outputs = inputs.stream().map(RecipeCost::output).collect(Collectors.toSet());
        var fallback = new HashMap<ResourceLocation, Value>();
        var seeds = new HashMap<ResourceLocation, Value>();
        var entityDrops = new HashMap<ResourceLocation, Value>();
        var higherPriority = new java.util.HashSet<>(itemRules.keySet());
        var known = new HashMap<ResourceLocation, Value>();
        for (var itemId : BuiltInRegistries.ITEM.keySet()) {
            var rule = itemRules.get(itemId);
            if (rule != null) {
                known.put(itemId, value(cost, rule.scarcity(), Layer.OVERRIDE));
                continue;
            }
            Double ore = sources.oreItems().get(itemId);
            if (ore != null) {
                known.put(itemId, value(cost, ore, Layer.WORLDGEN));
                higherPriority.add(itemId);
                continue;
            }
            boolean recipeOutput = outputs.contains(itemId);
            Double loot = sources.lootItems().get(itemId);
            boolean natural = data.natural().contains(itemId);
            Value source = loot == null ? null : value(cost, loot, Layer.LOOT);
            if (natural || source == null) {
                var traits = data.traits().get(itemId);
                var estimate = new Value(cost.intrinsicScarcity(traits.rarity(), traits.hardness(), traits.block(),
                        natural || recipeOutput), Layer.INTRINSIC);
                if (source == null || natural && estimate.value() < source.value()) {
                    source = estimate;
                }
            }
            fallback.put(itemId, source);
            if (!recipeOutput) {
                known.put(itemId, source);
            } else if (natural || loot != null) {
                var entity = sources.lootItems() instanceof OverwriteLootScarcity.Prices prices
                        ? prices.entityPrice(itemId, cost) : null;
                if (entity != null) {
                    var drop = value(cost, entity, Layer.LOOT);
                    entityDrops.put(itemId, drop);
                    known.put(itemId, drop);
                } else {
                    seeds.put(itemId, source);
                }
            }
        }
        return new Graph(inputs, higherPriority, known, seeds, entityDrops, cost,
                Math.min(MAX_RECIPE_PASSES, data.tuning().scarcity().recipePasses()), fallback);
    }

    static Snapshot finish(Inputs data, Graph graph) {
        var cost = graph.cost();
        var fallback = graph.fallback();
        fallback.putAll(graph.known());
        var blocks = new HashMap<ResourceLocation, Value>();
        for (var blockId : BuiltInRegistries.BLOCK.keySet()) {
            var itemId = data.blockItems().get(blockId);
            if (itemId != null) {
                blocks.put(blockId, fallback.get(itemId));
            } else {
                var rule = data.blockRules().get(blockId);
                Double ore = data.sources().oreBlocks().get(blockId);
                blocks.put(blockId, rule == null
                        ? ore == null ? value(cost, cost.blockWithoutItemScarcity(), Layer.INTRINSIC)
                                : value(cost, ore, Layer.WORLDGEN)
                        : value(cost, rule.scarcity(), Layer.OVERRIDE));
            }
        }
        return new Snapshot(blocks, fallback);
    }

    /** The rarities written down in the data packs. */
    public static final class Rules {
        private final List<Rule> rules;

        private Rules(List<Rule> rules) {
            this.rules = rules;
        }

        public static Rules read(ResourceManager manager, Consumer<Supplier<String>> reportError) {
            return new Rules(readRules(manager, reportError));
        }
    }

    private static List<Rule> readRules(ResourceManager manager, Consumer<Supplier<String>> reportError) {
        var packs = manager.listPacks().toList();
        var packOrders = new HashMap<String, Integer>();
        for (int index = 0; index < packs.size(); index++) {
            packOrders.put(packs.get(index).packId(), index);
        }

        var rules = new ArrayList<Rule>();
        FILES.listMatchingResourceStacks(manager).entrySet().stream().sorted(Map.Entry.comparingByKey(IDS))
                .forEach(stack -> {
                    for (var resource : stack.getValue()) {
                        var sourcePack = resource.sourcePackId();
                        try {
                            rules.addAll(readRules(stack.getKey(), resource, packOrders.getOrDefault(sourcePack, -1)));
                        } catch (IOException | RuntimeException problem) {
                            reportError.accept(() -> "Cannot load " + stack.getKey() + " from " + sourcePack + ": "
                                    + problem.getMessage());
                        }
                    }
                });
        return rules;
    }

    private static List<Rule> readRules(ResourceLocation file, Resource resource, int packOrder) throws IOException {
        try (var reader = resource.openAsReader()) {
            var document = JsonParser.parseReader(reader).getAsJsonObject();
            var entries = document.getAsJsonObject("values");
            if (entries == null) {
                throw new IllegalArgumentException("missing values object");
            }
            var rules = new ArrayList<Rule>();
            for (var entry : entries.entrySet()) {
                String key = entry.getKey();
                boolean tag = key.startsWith("#");
                var id = ResourceLocation.tryParse(tag ? key.substring(1) : key);
                var amount = entry.getValue();
                if (id == null || id.getPath().isEmpty() || !amount.isJsonPrimitive()
                        || !amount.getAsJsonPrimitive().isNumber()) {
                    throw new IllegalArgumentException("invalid scarcity entry " + key);
                }
                double scarcity = amount.getAsDouble();
                if (!Double.isFinite(scarcity) || scarcity <= 0) {
                    throw new IllegalArgumentException("nonpositive or nonfinite scarcity for " + key);
                }
                rules.add(new Rule(id, tag, packOrder, file, scarcity));
            }
            return rules;
        }
    }

    public record NativeOverrides(Map<ResourceLocation, Double> entities, Map<ResourceLocation, Double> enchantments) {}

    public static NativeOverrides nativeOverrides(Rules files, Registry<?> enchantments) {
        return new NativeOverrides(overrideValues(BuiltInRegistries.ENTITY_TYPE, files.rules),
                overrideValues(enchantments, files.rules));
    }

    private static Map<ResourceLocation, Double> overrideValues(Registry<?> registry, List<Rule> rules) {
        var values = new HashMap<ResourceLocation, Double>();
        matchingRules(registry, rules).forEach((id, rule) -> values.put(id, rule.scarcity()));
        return Map.copyOf(values);
    }

    private static <T> Map<ResourceLocation, Rule> matchingRules(Registry<T> registry, List<Rule> rules) {
        var matches = new HashMap<ResourceLocation, Rule>();
        for (var rule : rules) {
            if (rule.tag()) {
                var tag = TagKey.create(registry.key(), rule.key());
                for (var holder : registry.getTagOrEmpty(tag)) {
                    matches.merge(registry.getKey(holder.value()), rule, OverwriteScarcity::preferred);
                }
            } else if (registry.containsKey(rule.key())) {
                matches.merge(rule.key(), rule, OverwriteScarcity::preferred);
            }
        }
        return matches;
    }

    private static Rule preferred(Rule left, Rule right) {
        return RULES.compare(left, right) >= 0 ? left : right;
    }

    private static List<RecipeCost> priced(List<ScarcityRecipe> recipes) {
        var inputs = new ArrayList<RecipeCost>();
        for (var recipe : recipes) {
            var slots = recipe.slots().stream().map(ScarcityRecipe.Slot::items).toList();
            if (!slots.isEmpty() && slots.stream().noneMatch(List::isEmpty)) {
                inputs.add(new RecipeCost(BuiltInRegistries.ITEM.getKey(recipe.output()), recipe.count(), slots));
            }
        }
        return inputs;
    }

    /** Alternatives shared by many recipes have one consumer list, even for a large tag. */
    private static final class Passes {
        private final List<RecipeCost> ordered;
        private final Map<ResourceLocation, List<List<Integer>>> users = new HashMap<>();
        private final Map<ResourceLocation, List<Integer>> producers = new HashMap<>();
        private final BitSet pending = new BitSet();
        private final BitSet removed = new BitSet();
        private final Value[] prices;

        Passes(List<RecipeCost> recipes, Set<ResourceLocation> overridden) {
            ordered = List.copyOf(recipes);
            prices = new Value[ordered.size()];
            var slots = new IdentityHashMap<List<ResourceLocation>, List<Integer>>();
            for (int i = 0; i < ordered.size(); i++) {
                var recipe = ordered.get(i);
                if (overridden.contains(recipe.output())) continue;
                pending.set(i);
                producers.computeIfAbsent(recipe.output(), key -> new ArrayList<>()).add(i);
                for (var slot : recipe.slots()) {
                    // Includes the original consumed by a duplication recipe.
                    var uses = slots.computeIfAbsent(slot, items -> {
                        var ids = new ArrayList<Integer>();
                        for (var item : items) users.computeIfAbsent(item, key -> new ArrayList<>()).add(ids);
                        return ids;
                    });
                    if (uses.isEmpty() || uses.getLast() != i) uses.add(i);
                }
            }
        }

        void changed(Set<ResourceLocation> items) {
            var seen = Collections.newSetFromMap(new IdentityHashMap<List<Integer>, Boolean>());
            for (var item : items) {
                for (var uses : users.getOrDefault(item, List.of())) {
                    if (seen.add(uses)) uses.forEach(pending::set);
                }
            }
            pending.andNot(removed);
        }

        void seeded(List<RecipeCost> recipes, Set<ResourceLocation> inserted) {
            if (recipes.size() != ordered.size()) {
                var kept = Collections.newSetFromMap(new IdentityHashMap<RecipeCost, Boolean>());
                kept.addAll(recipes);
                for (int i = 0; i < ordered.size(); i++) {
                    if (!kept.contains(ordered.get(i))) {
                        removed.set(i);
                        prices[i] = null;
                    }
                }
            }
            changed(inserted);
        }

        Map<ResourceLocation, Value> next(Map<ResourceLocation, Value> known, Map<ResourceLocation, Value> drops,
                OverwriteCost cost) {
            var cheapest = new IdentityHashMap<List<ResourceLocation>, Double>();
            var outputs = new java.util.HashSet<ResourceLocation>();
            for (int i = pending.nextSetBit(0); i >= 0; i = pending.nextSetBit(i + 1)) {
                var recipe = ordered.get(i);
                double unit = recipe.unit(known, cheapest);
                prices[i] = Double.isFinite(unit) ? value(cost, unit, Layer.RECIPE) : null;
                outputs.add(recipe.output());
            }
            pending.clear();
            var next = new HashMap<ResourceLocation, Value>();
            for (var output : outputs) {
                // The drop wins a tie, then the first recipe in the original order. Never bid the old price.
                Value best = drops.get(output);
                for (int i : producers.get(output)) {
                    var price = prices[i];
                    if (price != null && (best == null || price.value() < best.value())) best = price;
                }
                if (best != null && !best.equals(known.get(output))) next.put(output, best);
            }
            return next;
        }
    }

    static void resolveRecipes(List<RecipeCost> recipes, Set<ResourceLocation> overridden,
            Map<ResourceLocation, Value> known, Map<ResourceLocation, Value> seeds,
            Map<ResourceLocation, Value> entityDrops, OverwriteCost cost, int maxPasses) {
        // First exhaust paths that do not require a provisional price. In particular a
        // recoloring cycle can be grounded by crafting white wool from string.
        var passes = new Passes(recipes, overridden);
        boolean seeded = false;
        for (int pass = 0; pass < maxPasses; pass++) {
            var next = passes.next(known, entityDrops, cost);
            if (next.isEmpty()) {
                if (seeded || seeds.isEmpty()) return;
                passes.seeded(recipes, seedCycles(recipes, known, seeds, cost));
                seeded = true;
            } else {
                known.putAll(next);
                passes.changed(next.keySet());
            }
        }
        validate(recipes, known, cost);
    }

    private static void validate(List<RecipeCost> recipes, Map<ResourceLocation, Value> known, OverwriteCost cost) {
        // A non-converging pack cycle must not leave a price derived from a superseded
        // input. Validate only published results, without extending the 32-step frontier.
        var users = new HashMap<ResourceLocation, Set<ResourceLocation>>();
        var supported = new java.util.HashSet<ResourceLocation>();
        var cheapest = new IdentityHashMap<List<ResourceLocation>, Double>();
        for (var recipe : recipes) {
            var output = known.get(recipe.output());
            if (output == null || output.layer() != Layer.RECIPE) continue;
            double unit = recipe.unit(known, cheapest);
            if (Double.isFinite(unit) && Math.abs(cost.boundedScarcity(unit) - output.value()) <= 1e-9) {
                supported.add(recipe.output());
            }
            for (var slot : recipe.slots()) {
                for (var item : slot) {
                    users.computeIfAbsent(item, ignored -> new java.util.HashSet<>()).add(recipe.output());
                }
            }
        }
        var invalid = new java.util.ArrayDeque<ResourceLocation>();
        known.forEach((id, price) -> {
            if (price.layer() == Layer.RECIPE && !supported.contains(id)) invalid.add(id);
        });
        while (!invalid.isEmpty()) {
            var item = invalid.remove();
            if (known.remove(item) != null) invalid.addAll(users.getOrDefault(item, Set.of()));
        }
    }

    private static Set<ResourceLocation> seedCycles(List<RecipeCost> recipes, Map<ResourceLocation, Value> known,
            Map<ResourceLocation, Value> seeds, OverwriteCost cost) {
        // At this point no recipe can resolve another price without an external seed.
        // Normalize reciprocal storage seeds once. Otherwise two different initial
        // prices simply exchange places on alternate passes (wheat and hay).
        var packs = new HashMap<ResourceLocation, RecipeCost>();
        var producers = new HashMap<ResourceLocation, Integer>();
        for (var recipe : recipes) {
            producers.merge(recipe.output(), 1, Integer::sum);
            if (recipe.count() == 1 && recipe.slots().size() > 1 && !known.containsKey(recipe.output())) {
                var first = recipe.slots().getFirst();
                if (first.size() == 1 && recipe.slots().stream().allMatch(first::equals)) {
                    packs.put(recipe.output(), recipe);
                }
            }
        }
        var circular = new java.util.HashSet<RecipeCost>();
        for (var unpack : recipes) {
            if (unpack.count() <= 1 || known.containsKey(unpack.output())) continue;
            for (var slot : unpack.slots()) {
                if (slot.size() != 1) continue;
                var pack = packs.get(slot.getFirst());
                if (pack == null || pack.slots().size() != unpack.count()
                        || !pack.slots().getFirst().getFirst().equals(unpack.output())) continue;
                var packed = seeds.get(pack.output());
                var loose = seeds.get(unpack.output());
                if (unpack.slots().size() > 1) {
                    // With no independent block source, repacking then unpacking the same
                    // units plus additional containers cannot produce the first unit.
                    if (packed == null && loose != null && producers.get(pack.output()) == 1) circular.add(unpack);
                } else if (packed != null && loose != null) {
                    double unit = cost.boundedScarcity(Math.min(loose.value(), packed.value() / unpack.count()));
                    seeds.put(unpack.output(), value(cost, unit, Layer.RECIPE));
                    seeds.put(pack.output(), value(cost, unit * unpack.count(), Layer.RECIPE));
                }
            }
        }
        recipes.removeAll(circular);
        var inserted = new java.util.HashSet<ResourceLocation>();
        seeds.forEach((id, value) -> {
            if (known.putIfAbsent(id, value) == null) inserted.add(id);
        });
        return inserted;
    }

    private static Value value(OverwriteCost cost, double amount, Layer layer) {
        return new Value(cost.boundedScarcity(amount), layer);
    }

    private record Intrinsic(OverwriteCost.ItemRarity rarity, double hardness, boolean block) {}

    private static Intrinsic intrinsic(Item item, Block block) {
        var rarity = switch (item.getDefaultInstance().getRarity()) {
            case UNCOMMON -> OverwriteCost.ItemRarity.UNCOMMON;
            case RARE -> OverwriteCost.ItemRarity.RARE;
            case EPIC -> OverwriteCost.ItemRarity.EPIC;
            default -> OverwriteCost.ItemRarity.COMMON;
        };
        double hardness = block == null ? 0 : block.defaultBlockState().getDestroySpeed(EmptyBlockGetter.INSTANCE,
                BlockPos.ZERO);
        return new Intrinsic(rarity, hardness, block != null);
    }

    private record Rule(ResourceLocation key, boolean tag, int packOrder, ResourceLocation file, double scarcity) {}

    record RecipeCost(ResourceLocation output, int count, List<List<ResourceLocation>> slots) {
        /** @param cheapest what this has found for the slots with a choice while {@code known} stayed the same; tags share theirs */
        double unit(Map<ResourceLocation, Value> known, Map<List<ResourceLocation>, Double> cheapest) {
            double total = 0;
            int produced = count;
            for (var alternatives : slots) {
                // A duplication recipe consumes an original. Solve x = (x + ingredients) / n
                // exactly, but require an existing seed before it can participate.
                if (alternatives.size() == 1 && alternatives.getFirst().equals(output)) {
                    if (!known.containsKey(output)) return Double.POSITIVE_INFINITY;
                    produced--;
                    continue;
                }
                total += alternatives.size() == 1 ? cheapest(alternatives, known)
                        : cheapest.computeIfAbsent(alternatives, items -> cheapest(items, known));
                if (!Double.isFinite(total)) {
                    return total;
                }
            }
            return produced > 0 ? total / produced : Double.POSITIVE_INFINITY;
        }

        private static double cheapest(List<ResourceLocation> items, Map<ResourceLocation, Value> known) {
            double cheapest = Double.POSITIVE_INFINITY;
            for (var item : items) {
                var candidate = known.get(item);
                if (candidate != null) cheapest = Math.min(cheapest, candidate.value());
            }
            return cheapest;
        }
    }
}
