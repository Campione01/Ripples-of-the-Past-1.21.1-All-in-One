package rotp.addons.twoh.overwrite;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.random.SimpleWeightedRandomList;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.util.valueproviders.WeightedListInt;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.minecraft.world.level.levelgen.placement.RarityFilter;
import net.minecraft.world.level.levelgen.structure.templatesystem.AlwaysTrueTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RandomBlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RandomBlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

/** Estimates direct vanilla-style ore placements from the server's bound biome generation settings. */
public final class OverwriteOreScarcity {
    private static final Comparator<ResourceLocation> IDS = ResourceLocation::compareNamespaced;
    private static final Codec<SimpleWeightedRandomList<IntProvider>> COUNTS =
            SimpleWeightedRandomList.wrappedCodec(IntProvider.CODEC);
    private static final Set<PlacementModifierType<?>> POSITIONAL = Set.of(
            PlacementModifierType.IN_SQUARE, PlacementModifierType.HEIGHT_RANGE, PlacementModifierType.HEIGHTMAP,
            PlacementModifierType.RANDOM_OFFSET, PlacementModifierType.BIOME_FILTER);

    private OverwriteOreScarcity() {}

    public record Estimates(Map<ResourceLocation, Double> blocks, Map<ResourceLocation, Double> items,
                            Map<ResourceLocation, Double> expectedBlocksPerChunk) {
        public Estimates {
            blocks = orderedCopy(blocks);
            items = orderedCopy(items);
            expectedBlocksPerChunk = orderedCopy(expectedBlocksPerChunk);
        }
    }

    /**
     * Use after the server's biome modifiers have been applied. The item map names the ore block's own item
     * equivalent. Materials obtainable through its loot table are a separate layer integration.
     */
    public static Estimates estimate(RegistryAccess registries, OverwriteTuning tuning, Consumer<Supplier<String>> reportSkipped) {
        return estimate(registries, tuning, reportSkipped, Runnable::run).get();
    }

    public static Supplier<Estimates> estimate(RegistryAccess registries, OverwriteTuning tuning,
            Consumer<Supplier<String>> reportSkipped, Consumer<Runnable> work) {
        var biomes = registries.registry(Registries.BIOME);
        if (biomes.isEmpty()) {
            reportSkipped.accept(() -> "Cannot estimate ore scarcity: no biome registry");
            return () -> new Estimates(Map.of(), Map.of(), Map.of());
        }

        var rates = new TreeMap<ResourceLocation, Double>(IDS);
        var seen = new HashSet<Holder<PlacedFeature>>();
        var orderedBiomes = biomes.get().holders()
                .sorted(Comparator.comparing(biome -> biome.key().location(), IDS)).toList();
        orderedBiomes.forEach(biome -> work.accept(() -> {
            var steps = biome.value().getGenerationSettings().features();
            for (int step = 0; step < steps.size(); step++) {
                var placements = steps.get(step);
                for (int index = 0; index < placements.size(); index++) {
                    var placed = placements.get(index);
                    if (seen.add(placed)) {
                        String label = placed.unwrapKey().map(key -> key.location().toString())
                                .orElse(biome.key().location() + " (inline step " + step + ", entry " + index + ")");
                        accumulate(placed, label, rates, reportSkipped);
                    }
                }
            }
        }));
        return () -> estimates(registries, tuning, rates);
    }

    private static Estimates estimates(RegistryAccess registries, OverwriteTuning tuning, TreeMap<ResourceLocation, Double> rates) {
        // Keep the complete measurement, including ordinary rock placed in veins. Only
        // economic seeds can propagate to drops or block a cheaper recipe.
        var defaults = new HashSet<Block>();
        registries.registry(Registries.NOISE_SETTINGS).ifPresent(settings ->
                settings.forEach(noise -> defaults.add(noise.defaultBlock().getBlock())));
        var deposits = new TreeMap<>(rates);
        deposits.keySet().removeIf(id -> hostRock(BuiltInRegistries.BLOCK.get(id), defaults));
        return seeds(deposits, rates, new OverwriteCost(tuning));
    }

    private static boolean hostRock(Block block, Set<Block> defaults) {
        // These four vanilla decorative deposits have established worldgen prices.
        if (block == Blocks.GRANITE || block == Blocks.DIORITE || block == Blocks.ANDESITE || block == Blocks.TUFF) {
            return false;
        }
        return defaults.contains(block) || block.defaultBlockState().getTags().anyMatch(tag -> {
            String path = tag.location().getPath();
            return path.equals("base_stone") || path.startsWith("base_stone_") || path.endsWith("_ore_replaceables");
        });
    }

    private static void accumulate(Holder<PlacedFeature> holder, String label, Map<ResourceLocation, Double> rates,
            Consumer<Supplier<String>> reportSkipped) {
        PlacedFeature placed;
        OreConfiguration ore;
        boolean scattered;
        try {
            placed = holder.value();
            var configured = placed.feature().value();
            if (!(configured.config() instanceof OreConfiguration config)) {
                return;
            }
            ore = config;
            scattered = configured.feature() == Feature.SCATTERED_ORE;
            if (!scattered && configured.feature() != Feature.ORE) {
                reportSkipped.accept(() -> "Skipped ore placement " + label + " for " + outputIds(ore)
                        + ": unsupported feature type " + BuiltInRegistries.FEATURE.getKey(configured.feature()));
                return;
            }
        } catch (RuntimeException problem) {
            reportSkipped.accept(() -> "Cannot resolve placed feature " + label + ": " + problem.getMessage());
            return;
        }

        try {
            double opportunities = ore.size * (scattered ? 0.5 : 1.0);
            for (var modifier : placed.placement()) {
                opportunities *= placementRate(modifier);
            }
            if (!Double.isFinite(opportunities) || opportunities < 0) {
                throw new IllegalArgumentException("invalid expected count");
            }
            if (opportunities == 0 || ore.targetStates.isEmpty()) {
                return;
            }

            var weights = new TreeMap<ResourceLocation, Double>(IDS);
            for (var target : ore.targetStates) {
                var id = BuiltInRegistries.BLOCK.getKey(target.state.getBlock());
                weights.merge(id, targetWeight(target.target), Math::max);
            }
            // Host rock coverage is unknown. Split attempts evenly between distinct replacement block kinds.
            double share = opportunities / weights.size();
            weights.forEach((id, weight) -> {
                if (weight > 0) {
                    rates.merge(id, share * weight, Double::sum);
                }
            });
        } catch (RuntimeException problem) {
            reportSkipped.accept(() -> "Skipped ore placement " + label + " for " + outputIds(ore) + ": " + problem.getMessage());
        }
    }

    private static double placementRate(PlacementModifier modifier) {
        if (modifier instanceof CountPlacement count) {
            return mean(readField(count, CountPlacement.CODEC, "count", IntProvider.NON_NEGATIVE_CODEC));
        }
        if (modifier instanceof RarityFilter rarity) {
            int chance = readField(rarity, RarityFilter.CODEC, "chance", Codec.INT);
            if (chance <= 0) {
                throw new IllegalArgumentException("invalid rarity chance " + chance);
            }
            return 1.0 / chance;
        }
        if (POSITIONAL.contains(modifier.type())) {
            return 1.0;
        }
        throw new IllegalArgumentException("unsupported placement modifier "
                + BuiltInRegistries.PLACEMENT_MODIFIER_TYPE.getKey(modifier.type()));
    }

    private static double mean(IntProvider count) {
        return switch (count) {
            case ConstantInt constant -> constant.getValue();
            case UniformInt uniform -> (uniform.getMinValue() + (double) uniform.getMaxValue()) / 2;
            case WeightedListInt weighted -> {
                var entries = readField(weighted, WeightedListInt.CODEC, "distribution", COUNTS).unwrap();
                double total = 0;
                long weightSum = 0;
                for (var entry : entries) {
                    int weight = entry.getWeight().asInt();
                    if (weight > 0) {
                        total += weight * mean(entry.data());
                        weightSum += weight;
                    }
                }
                if (weightSum == 0) {
                    throw new IllegalArgumentException("weighted count contains no positive weights");
                }
                yield total / weightSum;
            }
            default -> throw new IllegalArgumentException("unsupported count provider "
                    + BuiltInRegistries.INT_PROVIDER_TYPE.getKey(count.getType()));
        };
    }

    private static double targetWeight(RuleTest rule) {
        return switch (rule) {
            case RandomBlockMatchTest random -> probability(
                    readField(random, RandomBlockMatchTest.CODEC, "probability", Codec.FLOAT));
            case RandomBlockStateMatchTest random -> probability(
                    readField(random, RandomBlockStateMatchTest.CODEC, "probability", Codec.FLOAT));
            case AlwaysTrueTest ignored -> 1.0;
            case BlockMatchTest ignored -> 1.0;
            case BlockStateMatchTest ignored -> 1.0;
            case TagMatchTest ignored -> 1.0;
            default -> throw new IllegalArgumentException("unsupported target predicate");
        };
    }

    private static double probability(float probability) {
        if (!Float.isFinite(probability)) {
            throw new IllegalArgumentException("invalid target probability");
        }
        return Math.clamp(probability, 0, 1);
    }

    private static <T, V> V readField(T object, MapCodec<T> codec, String name, Codec<V> field) {
        var encoded = codec.codec().encodeStart(JsonOps.INSTANCE, object).getOrThrow(IllegalArgumentException::new);
        var value = encoded.getAsJsonObject().get(name);
        if (value == null) {
            throw new IllegalArgumentException("missing codec field " + name);
        }
        return field.parse(JsonOps.INSTANCE, value).getOrThrow(IllegalArgumentException::new);
    }

    private static Estimates seeds(Map<ResourceLocation, Double> rates,
            Map<ResourceLocation, Double> measured, OverwriteCost cost) {
        var blockItems = new TreeMap<ResourceLocation, ResourceLocation>(IDS);
        var itemRates = new TreeMap<ResourceLocation, Double>(IDS);
        rates.forEach((id, rate) -> {
            var item = BuiltInRegistries.BLOCK.get(id).asItem();
            if (item != Items.AIR) {
                var itemId = BuiltInRegistries.ITEM.getKey(item);
                blockItems.put(id, itemId);
                itemRates.merge(itemId, rate, Double::sum);
            }
        });

        var items = new TreeMap<ResourceLocation, Double>(IDS);
        itemRates.forEach((item, rate) -> items.put(item, cost.oreScarcity(rate)));
        var blocks = new TreeMap<ResourceLocation, Double>(IDS);
        rates.forEach((block, rate) -> {
            var item = blockItems.get(block);
            blocks.put(block, item == null ? cost.oreScarcity(rate) : items.get(item));
        });
        return new Estimates(blocks, items, measured);
    }

    private static Map<ResourceLocation, Double> orderedCopy(Map<ResourceLocation, Double> values) {
        var ordered = new TreeMap<ResourceLocation, Double>(IDS);
        ordered.putAll(values);
        return Collections.unmodifiableMap(ordered);
    }

    private static String outputIds(OreConfiguration ore) {
        return ore.targetStates.stream().map(target -> BuiltInRegistries.BLOCK.getKey(target.state.getBlock()))
                .distinct().sorted(IDS).toList().toString();
    }
}
