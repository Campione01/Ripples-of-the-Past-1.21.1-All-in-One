package rotp.addons.twoh.overwrite;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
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
import net.minecraft.world.item.ItemStack;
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
            lootItems = Map.copyOf(lootItems);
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
            Consumer<String> reportError) {
        return build(resources, recipes, registries, tuning, obtainableOutsideRecipes, Sources.EMPTY, reportError);
    }

    public static Snapshot build(ResourceManager resources, Collection<RecipeHolder<?>> recipes,
            HolderLookup.Provider registries, OverwriteTuning tuning, Set<ResourceLocation> obtainableOutsideRecipes,
            Sources sources, Consumer<String> reportError) {
        var cost = new OverwriteCost(tuning);
        var rules = readRules(resources, reportError);
        var blockRules = matchingRules(BuiltInRegistries.BLOCK, rules);
        var itemRules = matchingRules(BuiltInRegistries.ITEM, rules);
        var blockItems = new HashMap<ResourceLocation, ResourceLocation>();
        var defaultBlocks = new HashMap<ResourceLocation, Block>();
        BuiltInRegistries.BLOCK.keySet().stream().sorted(IDS).forEach(blockId -> {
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
        });

        var inputs = readRecipes(recipes, registries, reportError);
        var outputs = inputs.stream().map(RecipeCost::output).collect(Collectors.toSet());
        var fallback = new HashMap<ResourceLocation, Value>();
        var lootInputs = new HashMap<ResourceLocation, Value>();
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
            var item = BuiltInRegistries.ITEM.get(itemId);
            var block = defaultBlocks.get(itemId);
            Double loot = sources.lootItems().get(itemId);
            var fallbackValue = loot != null ? value(cost, loot, Layer.LOOT)
                    : new Value(intrinsic(cost, item, block,
                            recipeOutput || obtainableOutsideRecipes.contains(itemId)), Layer.INTRINSIC);
            fallback.put(itemId, fallbackValue);
            if (!recipeOutput) {
                known.put(itemId, fallbackValue);
            } else if (loot != null) {
                lootInputs.put(itemId, fallbackValue);
            }
        }
        resolveRecipes(inputs, higherPriority, known, lootInputs, cost,
                Math.min(MAX_RECIPE_PASSES, tuning.scarcity().recipePasses()));

        fallback.putAll(known);
        var blocks = new HashMap<ResourceLocation, Value>();
        for (var blockId : BuiltInRegistries.BLOCK.keySet()) {
            var itemId = blockItems.get(blockId);
            if (itemId != null) {
                blocks.put(blockId, fallback.get(itemId));
            } else {
                var rule = blockRules.get(blockId);
                Double ore = sources.oreBlocks().get(blockId);
                blocks.put(blockId, rule == null
                        ? ore == null ? value(cost, cost.blockWithoutItemScarcity(), Layer.INTRINSIC)
                                : value(cost, ore, Layer.WORLDGEN)
                        : value(cost, rule.scarcity(), Layer.OVERRIDE));
            }
        }
        return new Snapshot(blocks, fallback);
    }

    private static List<Rule> readRules(ResourceManager manager, Consumer<String> reportError) {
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
                            reportError.accept("Cannot load " + stack.getKey() + " from " + sourcePack + ": "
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

    public static NativeOverrides nativeOverrides(ResourceManager resources, Registry<?> enchantments,
            Consumer<String> diagnostics) {
        var rules = readRules(resources, diagnostics);
        return new NativeOverrides(overrideValues(BuiltInRegistries.ENTITY_TYPE, rules),
                overrideValues(enchantments, rules));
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

    private static List<RecipeCost> readRecipes(Collection<RecipeHolder<?>> recipes, HolderLookup.Provider registries,
            Consumer<String> reportError) {
        var inputs = new ArrayList<RecipeCost>();
        for (var holder : recipes.stream().sorted(Comparator.comparing(RecipeHolder::id, IDS)).toList()) {
            try {
                var recipe = holder.value();
                var result = recipe.getResultItem(registries);
                if (result.isEmpty()) {
                    continue;
                }
                var slots = recipe.getIngredients().stream().filter(ingredient -> !ingredient.isEmpty())
                        .map(ingredient -> Arrays.stream(ingredient.getItems()).filter(stack -> !stack.isEmpty())
                                .map(ItemStack::getItem).map(BuiltInRegistries.ITEM::getKey).distinct().toList())
                        .toList();
                if (!slots.isEmpty() && slots.stream().noneMatch(List::isEmpty)) {
                    inputs.add(new RecipeCost(BuiltInRegistries.ITEM.getKey(result.getItem()), result.getCount(), slots));
                }
            } catch (RuntimeException problem) {
                reportError.accept("Cannot read ingredients for " + holder.id() + ": " + problem.getMessage());
            }
        }
        return inputs;
    }

    private static void resolveRecipes(List<RecipeCost> recipes, Set<ResourceLocation> overridden,
            Map<ResourceLocation, Value> known, Map<ResourceLocation, Value> lootInputs, OverwriteCost cost, int maxPasses) {
        for (int pass = 0; pass < maxPasses; pass++) {
            // Use the previous pass for all inputs so a chain takes the same passes in every recipe order.
            var ingredients = new HashMap<>(lootInputs);
            ingredients.putAll(known);
            var improved = new HashMap<ResourceLocation, Value>();
            for (var recipe : recipes) {
                if (overridden.contains(recipe.output())) {
                    continue;
                }
                double total = recipe.total(ingredients);
                if (!Double.isFinite(total)) {
                    continue;
                }
                var candidate = value(cost, total / recipe.count(), Layer.RECIPE);
                var previous = known.get(recipe.output());
                if (previous == null || candidate.value() < previous.value()) {
                    improved.merge(recipe.output(), candidate,
                            (left, right) -> left.value() <= right.value() ? left : right);
                }
            }
            if (improved.isEmpty()) {
                return;
            }
            known.putAll(improved);
        }
    }

    private static Value value(OverwriteCost cost, double amount, Layer layer) {
        return new Value(cost.boundedScarcity(amount), layer);
    }

    private static double intrinsic(OverwriteCost cost, Item item, Block block, boolean obtainable) {
        var rarity = switch (item.getDefaultInstance().getRarity()) {
            case UNCOMMON -> OverwriteCost.ItemRarity.UNCOMMON;
            case RARE -> OverwriteCost.ItemRarity.RARE;
            case EPIC -> OverwriteCost.ItemRarity.EPIC;
            default -> OverwriteCost.ItemRarity.COMMON;
        };
        double hardness = block == null ? 0 : block.defaultBlockState().getDestroySpeed(EmptyBlockGetter.INSTANCE,
                BlockPos.ZERO);
        return cost.intrinsicScarcity(rarity, hardness, block != null, obtainable);
    }

    private record Rule(ResourceLocation key, boolean tag, int packOrder, ResourceLocation file, double scarcity) {}

    private record RecipeCost(ResourceLocation output, int count, List<List<ResourceLocation>> slots) {
        private double total(Map<ResourceLocation, Value> known) {
            double total = 0;
            for (var alternatives : slots) {
                double cheapest = Double.POSITIVE_INFINITY;
                for (var ingredient : alternatives) {
                    var candidate = known.get(ingredient);
                    if (candidate != null) {
                        cheapest = Math.min(cheapest, candidate.value());
                    }
                }
                total += cheapest;
                if (!Double.isFinite(total)) {
                    return total;
                }
            }
            return total;
        }
    }
}
