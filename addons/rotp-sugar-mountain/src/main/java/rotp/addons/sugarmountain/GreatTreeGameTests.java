package rotp.addons.sugarmountain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GreatTreeGameTests {
    private static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(SugarMountainAddon.MOD_ID, "great_tree");
    private static final long[] SEEDS = {7_310_773L, 1L, 20_261_125L, -4_172_144_997_902_289_642L};

    private GreatTreeGameTests() {}

    /** Clip the real production piece to the one block in the empty fixture, moving the trunk between samples. */
    @GameTest(template = "empty", batch = "sugar_tree", timeoutTicks = 40)
    public static void greatTreePlacesOneSpringAndReleasesFruit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos sample = helper.absolutePos(BlockPos.ZERO);
        BlockState before = level.getBlockState(sample);
        try {
            BlockState center = sample(level, sample, sample.north(7));
            helper.assertTrue(center.is(GreatTree.SPRING.get()) && center.getFluidState().is(Fluids.WATER)
                    && SpringBlock.source(center, sample).equals(sample)
                    && level.getBlockTicks().hasScheduledTick(sample, GreatTree.SPRING.get()),
                    "The central spring must be water with a scheduled guardian check");
            BlockState rim = sample(level, sample, sample.north(7).west(3));
            helper.assertTrue(rim.is(GreatTree.SPRING.get()) && SpringBlock.source(rim, sample).equals(sample.west(3)),
                    "The east bank must identify the same spring as the centre");
            helper.assertTrue(sample(level, sample, sample.north(4).below()).isAir(),
                    "The guardian's ledge must have room under the arch");
            BlockPos trunk = sample.north(4).below(6);
            BlockState socket = sample(level, sample, trunk);
            helper.assertTrue(socket.is(GreatTree.FRUIT.get()) && !socket.getValue(GreatTreeFruitBlock.OCCUPIED),
                    "The first fruit must start dormant");
            GreatTreeFruitBlock.refresh(level, GreatTree.source(trunk), 1);
            helper.assertTrue(level.getBlockState(sample).getValue(GreatTreeFruitBlock.OCCUPIED),
                    "Assimilation must bring a face out of the bark");
            GreatTreeFruitBlock.refresh(level, GreatTree.source(trunk), 0);
            helper.assertTrue(level.getBlockState(sample).equals(socket), "Release must retire the face");
        }
        finally {
            level.setBlock(sample, before, Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }

    /** The spacing waits for the world to be reopened: the sets of two more worlds in one run of the game. */
    @GameTest(template = "empty", batch = "sugar_tree_spacing", timeoutTicks = 40)
    public static void everyOpenedWorldSpacesTreesByTheSetting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int before = GreatTree.SPACING.getRaw();
        try {
            for (int spacing : new int[] {40, 500}) {
                GreatTree.SPACING.set(spacing);
                expectSpacing(helper, reopened(level), spacing);
            }
            expectSpacing(helper, level.registryAccess(), before);
        }
        finally {
            // memory-only: the config file is never saved here
            GreatTree.SPACING.set(before);
        }
        helper.succeed();
    }

    /** A landmark with the settings as they come: every tree of four vanilla worlds, 86,000 blocks wide each. */
    @GameTest(template = "empty", batch = "sugar_tree_density", timeoutTicks = 1200)
    public static void greatTreesStandFarApartByDefault(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RegistryAccess access = level.registryAccess();
        int before = GreatTree.SPACING.getRaw();
        RandomSpreadStructurePlacement trees;
        try {
            // an older config file keeps its own number
            GreatTree.SPACING.set(GreatTree.SPACING.getDefault());
            trees = placement(reopened(level));
        }
        finally {
            GreatTree.SPACING.set(before);
        }
        var noise = access.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var generator = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(access
                .registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), noise);
        Structure tree = access.registryOrThrow(Registries.STRUCTURE)
                .getOrThrow(ResourceKey.create(Registries.STRUCTURE, ID));
        int half = 45_000 / (16 * trees.spacing());
        double area = SEEDS.length * Math.pow(2 * half * 16 * trees.spacing() / 10_000.0, 2);
        int all = 0;
        int near = 0;
        for (long seed : SEEDS) {
            var random = RandomState.create(noise.value(), access.lookupOrThrow(Registries.NOISE), seed);
            List<ChunkPos> found = new ArrayList<>();
            for (int x = -half; x < half; x++) {
                for (int z = -half; z < half; z++) {
                    ChunkPos chunk = trees.getPotentialStructureChunk(seed, x * trees.spacing(), z * trees.spacing());
                    if (tree.generate(access, generator, generator.getBiomeSource(), random,
                            level.getStructureManager(), seed, chunk, 0, level, tree.biomes()::contains).isValid()) {
                        found.add(chunk);
                    }
                }
            }
            all += found.size();
            for (ChunkPos one : found) {
                if (found.stream().anyMatch(other -> other != one
                        && Math.hypot(one.x - other.x, one.z - other.z) * 16 < 3_000)) {
                    near++;
                }
            }
        }
        double density = all / area;
        helper.assertTrue(density > 0.1 && density < 0.3 && near * 10 <= all, String.format(Locale.ROOT,
                "%.2f Great Trees per 10000 x 10000 blocks, %d of %d nearer than 3000 to the next",
                density, near, all));
        helper.succeed();
    }

    /** The structure sets of a world opened now. */
    private static RegistryAccess reopened(ServerLevel level) {
        return RegistryDataLoader.load(level.getServer().getResourceManager(), level.registryAccess(),
                List.of(new RegistryDataLoader.RegistryData<>(
                        Registries.STRUCTURE_SET, StructureSet.DIRECT_CODEC, false)));
    }

    private static RandomSpreadStructurePlacement placement(RegistryAccess world) {
        return (RandomSpreadStructurePlacement) world.registryOrThrow(Registries.STRUCTURE_SET)
                .getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, ID)).placement();
    }

    private static void expectSpacing(GameTestHelper helper, RegistryAccess world, int spacing) {
        var trees = placement(world);
        helper.assertTrue(trees.spacing() == spacing && trees.separation() == spacing / 2,
                "A world opened with spacing " + spacing + " places Great Trees with "
                        + trees.spacing() + "/" + trees.separation());
    }

    private static BlockState sample(ServerLevel level, BlockPos sample, BlockPos trunk) {
        level.setBlock(sample, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        GreatTree.Piece piece = new GreatTree.Piece(level.getStructureManager(), trunk);
        piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                level.getRandom(), new BoundingBox(sample), new ChunkPos(sample), trunk);
        return level.getBlockState(sample);
    }
}
