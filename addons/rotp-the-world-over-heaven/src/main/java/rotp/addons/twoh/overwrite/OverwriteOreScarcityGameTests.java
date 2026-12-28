package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Lifecycle;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.random.SimpleWeightedRandomList;
import net.minecraft.util.valueproviders.BiasedToBottomInt;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.util.valueproviders.WeightedListInt;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.NoiseThresholdCountPlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.RarityFilter;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.RandomBlockMatchTest;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteOreScarcityGameTests {
    private OverwriteOreScarcityGameTests() {}

    @GameTest(template = "empty", batch = "twohScarcityOre")
    public static void o21OreRatesUseBiomeReferencesAndPublicModifierWeights(GameTestHelper helper) {
        var fixture = new Fixture();
        var main = fixture.place("iron", Feature.ORE, 8, List.of(target(Blocks.IRON_ORE)),
                CountPlacement.of(UniformInt.of(2, 4)), RarityFilter.onAverageOnceEvery(4), InSquarePlacement.spread());
        var extra = fixture.place("more_iron", Feature.ORE, 2, List.of(target(Blocks.IRON_ORE)));
        var count = SimpleWeightedRandomList.<IntProvider>builder()
                .add(ConstantInt.of(1), 1).add(ConstantInt.of(3), 3).build();
        var scattered = fixture.place("debris", Feature.SCATTERED_ORE, 8, List.of(target(Blocks.ANCIENT_DEBRIS)),
                CountPlacement.of(new WeightedListInt(count)), RarityFilter.onAverageOnceEvery(2));
        var alternatives = fixture.place("copper", Feature.ORE, 8, List.of(target(Blocks.COPPER_ORE),
                OreConfiguration.target(new RandomBlockMatchTest(Blocks.DEEPSLATE, 0.25F),
                        Blocks.DEEPSLATE_COPPER_ORE.defaultBlockState())));
        fixture.biome("alpha", List.of(main, extra, scattered, alternatives));
        fixture.biome("beta", List.of(main, scattered));

        var skipped = new ArrayList<String>();
        var registries = fixture.finish();
        var estimates = OverwriteOreScarcity.estimate(registries, OverwriteTuning.DEFAULT, reason -> skipped.add(reason.get()));
        near(helper, estimates.expectedBlocksPerChunk(), "iron_ore", 8);
        near(helper, estimates.expectedBlocksPerChunk(), "ancient_debris", 5);
        near(helper, estimates.expectedBlocksPerChunk(), "copper_ore", 4);
        near(helper, estimates.expectedBlocksPerChunk(), "deepslate_copper_ore", 1);
        near(helper, estimates.blocks(), "iron_ore", 2);
        near(helper, estimates.blocks(), "ancient_debris", 2.4);
        near(helper, estimates.blocks(), "deepslate_copper_ore", 12);
        helper.assertTrue(estimates.blocks().equals(estimates.items()) && skipped.isEmpty(),
                "O21 ore block/item maps diverged, or an approved vanilla-style placement was skipped: " + skipped);
        helper.assertTrue(estimates.equals(OverwriteOreScarcity.estimate(registries, OverwriteTuning.DEFAULT, reason -> skipped.add(reason.get()))),
                "O21 repeating the worldgen read changed the estimate");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcityOre")
    public static void o21UnreadableAndInactiveOreFeaturesSupplyNoSeeds(GameTestHelper helper) {
        var fixture = new Fixture();
        var readable = fixture.place("valid", Feature.ORE, 1, List.of(target(Blocks.IRON_ORE)),
                RarityFilter.onAverageOnceEvery(1000));
        var dynamic = fixture.place("noise", Feature.ORE, 6, List.of(target(Blocks.REDSTONE_ORE)),
                NoiseThresholdCountPlacement.of(-0.8, 10, 1));
        var unmodeledCount = fixture.place("biased", Feature.ORE, 4, List.of(target(Blocks.EMERALD_ORE)),
                CountPlacement.of(BiasedToBottomInt.of(1, 5)));
        var zero = fixture.place("zero", Feature.ORE, 2, List.of(target(Blocks.COAL_ORE)), CountPlacement.of(0));
        fixture.place("inactive", Feature.ORE, 9, List.of(target(Blocks.GOLD_ORE)),
                NoiseThresholdCountPlacement.of(-0.8, 10, 1));
        fixture.biome("present", List.of(readable, dynamic, unmodeledCount, zero));

        var skipped = new ArrayList<String>();
        var estimates = OverwriteOreScarcity.estimate(fixture.finish(), OverwriteTuning.DEFAULT, reason -> skipped.add(reason.get()));
        helper.assertTrue(estimates.blocks().keySet().equals(java.util.Set.of(id("iron_ore")))
                        && estimates.items().keySet().equals(estimates.blocks().keySet()),
                "O21 a zero-count, unsupported or biome-unreferenced placement supplied a seed: " + estimates);
        near(helper, estimates.expectedBlocksPerChunk(), "iron_ore", 0.001);
        near(helper, estimates.blocks(), "iron_ore", 300);
        helper.assertTrue(skipped.size() == 2
                        && skipped.stream().anyMatch(line -> line.contains("rotp_twoh:noise")
                                && line.contains("minecraft:redstone_ore") && line.contains("noise_threshold_count"))
                        && skipped.stream().anyMatch(line -> line.contains("rotp_twoh:biased")
                                && line.contains("minecraft:emerald_ore") && line.contains("biased_to_bottom")),
                "O21 the omitted active features must identify their output and unsupported modifier: " + skipped);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcityOre")
    public static void o21ServerBiomeRegistryProvidesVanillaOreSeeds(GameTestHelper helper) {
        var reports = new ArrayList<String>();
        var registry = helper.getLevel().registryAccess();
        var estimates = OverwriteOreScarcity.estimate(registry, OverwriteTuning.DEFAULT, reason -> reports.add(reason.get()));
        for (String ore : List.of("iron_ore", "deepslate_iron_ore", "ancient_debris", "gold_ore")) {
            ResourceLocation id = id(ore);
            var rate = estimates.expectedBlocksPerChunk().get(id);
            helper.assertTrue(rate != null && rate > 0 && estimates.blocks().get(id).equals(estimates.items().get(id)),
                    "O21 the live registry did not expose ore " + ore + ": " + reports);
        }
        // A pack can legitimately place ordinary rock via minecraft:ore. Control the feature type here.
        var fixture = new Fixture();
        var stone = new ConfiguredFeature<>(Feature.SIMPLE_BLOCK,
                new SimpleBlockConfiguration(BlockStateProvider.simple(Blocks.STONE)));
        var deepslate = fixture.place("deepslate", Feature.ORE, 64, List.of(target(Blocks.DEEPSLATE)),
                CountPlacement.of(2));
        fixture.biome("rocks", List.of(Holder.direct(new PlacedFeature(Holder.direct(stone), List.of())), deepslate));
        var rocks = OverwriteOreScarcity.estimate(fixture.finish(), OverwriteTuning.DEFAULT, reason -> reports.add(reason.get()));
        near(helper, rocks.expectedBlocksPerChunk(), "deepslate", 128);
        helper.assertTrue(rocks.expectedBlocksPerChunk().keySet().equals(java.util.Set.of(id("deepslate"))),
                "O21 the rock fixture estimate must hold only its own deepslate vein: " + rocks.expectedBlocksPerChunk());
        helper.assertTrue(!rocks.blocks().containsKey(id("stone")) && !rocks.items().containsKey(id("stone")),
                "O21 a non-ore biome feature produced an ore seed");
        helper.succeed();
    }

    private static OreConfiguration.TargetBlockState target(Block result) {
        return OreConfiguration.target(new BlockMatchTest(Blocks.STONE), result.defaultBlockState());
    }

    private static void near(GameTestHelper helper, Map<ResourceLocation, Double> values, String name, double expected) {
        var actual = values.get(id(name));
        helper.assertTrue(actual != null && Math.abs(actual - expected) < 1e-9,
                "O21 " + name + " expected " + expected + ", got " + actual);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    private static final class Fixture {
        private final MappedRegistry<PlacedFeature> placements =
                new MappedRegistry<>(Registries.PLACED_FEATURE, Lifecycle.stable());
        private final MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());

        private Holder<PlacedFeature> place(String name, Feature<OreConfiguration> feature, int size,
                List<OreConfiguration.TargetBlockState> targets, PlacementModifier... modifiers) {
            ConfiguredFeature<?, ?> configured = new ConfiguredFeature<>(feature, new OreConfiguration(targets, size));
            var placed = new PlacedFeature(Holder.direct(configured), List.of(modifiers));
            return placements.register(ResourceKey.create(Registries.PLACED_FEATURE, TheWorldOverHeavenAddon.id(name)),
                    placed, RegistrationInfo.BUILT_IN);
        }

        private void biome(String name, List<Holder<PlacedFeature>> features) {
            var generation = new BiomeGenerationSettings.PlainBuilder();
            features.forEach(placed -> generation.addFeature(GenerationStep.Decoration.UNDERGROUND_ORES, placed));
            var colors = new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0).skyColor(0).build();
            var biome = new Biome.BiomeBuilder().temperature(0.5F).downfall(0.5F).specialEffects(colors)
                    .generationSettings(generation.build()).mobSpawnSettings(MobSpawnSettings.EMPTY).build();
            biomes.register(ResourceKey.create(Registries.BIOME, TheWorldOverHeavenAddon.id(name)),
                    biome, RegistrationInfo.BUILT_IN);
        }

        private RegistryAccess finish() {
            return new RegistryAccess.ImmutableRegistryAccess(List.of(placements.freeze(), biomes.freeze()));
        }
    }
}
