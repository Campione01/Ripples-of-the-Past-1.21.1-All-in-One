package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;

import rotp.addons.d4c.world.DevilPalmPiece;
import rotp.addons.d4c.world.DevilPalmPlacement;
import rotp.addons.d4c.world.DevilPalmStructure;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Natural Devil's Palms on the vanilla Overworld generator (R773 corpse B; owner: rare, one per desert, lightweight):
 * a chunk that is no placement candidate takes no biome sample, a candidate at most
 * {@link DevilPalmStructure#BIOME_SAMPLES_PER_CANDIDATE}; the same seed gives the same starts and the check locate uses
 * agrees; no two Palms are closer than the separation; the configured footprint checks points around the candidate, and
 * a candidate holds a Palm, on its middle, exactly when its middle and its footprint's corners are desert and no earlier
 * neighbouring cell's candidate is; the piece gives its chest the part's loot table.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CDevilPalmGameTests {
    static final ResourceKey<StructureSet> SET = ResourceKey.create(Registries.STRUCTURE_SET, D4CAddon.id("devil_palm"));
    static final ResourceKey<Structure> STRUCTURE = ResourceKey.create(Registries.STRUCTURE, D4CAddon.id("devil_palm"));
    static final long SEED = 7_310_773L;
    // candidate cells sampled per axis: the sample-count test, and the layout test (about 65000 x 65000 blocks)
    static final int CELLS = 32;
    static final int LAYOUT_CELLS = 64;

    private D4CDevilPalmGameTests() {}

    /** The vanilla Overworld's biome source with every sample counted. */
    static final class CountingBiomeSource extends BiomeSource {
        final BiomeSource inner;
        final AtomicInteger samples = new AtomicInteger();

        CountingBiomeSource(BiomeSource inner) {
            this.inner = inner;
        }

        @Override
        protected MapCodec<? extends BiomeSource> codec() {
            return MapCodec.unit(this);
        }

        @Override
        protected Stream<Holder<Biome>> collectPossibleBiomes() {
            return inner.possibleBiomes().stream();
        }

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
            samples.incrementAndGet();
            return inner.getNoiseBiome(x, y, z, sampler);
        }
    }

    /** A vanilla Overworld generator, its random state, and a structure state with the given structure sets. */
    record World(CountingBiomeSource biomes, ChunkGenerator generator, RandomState random,
            ChunkGeneratorStructureState structures) {
        static World of(ServerLevel level, long seed, Stream<Holder<StructureSet>> sets) {
            RegistryAccess access = level.registryAccess();
            BiomeSource vanilla = MultiNoiseBiomeSource.createFromPreset(access
                    .registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                    .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
            CountingBiomeSource counting = new CountingBiomeSource(vanilla);
            Holder<NoiseGeneratorSettings> noise = access.registryOrThrow(Registries.NOISE_SETTINGS)
                    .getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
            ChunkGenerator generator = new NoiseBasedChunkGenerator(counting, noise);
            RandomState random = RandomState.create(noise.value(), access.lookupOrThrow(Registries.NOISE), seed);
            return new World(counting, generator, random,
                    ChunkGeneratorStructureState.createForFlat(random, seed, counting, sets));
        }

        static World palms(ServerLevel level, long seed) {
            return of(level, seed, Stream.of(level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET)
                    .getHolderOrThrow(SET)));
        }

        /** Runs the vanilla structure stage for one chunk; the Palm start it made, or null. */
        StructureStart createStructures(ServerLevel level, ChunkPos chunk) {
            ProtoChunk proto = new ProtoChunk(chunk, UpgradeData.EMPTY, level,
                    level.registryAccess().registryOrThrow(Registries.BIOME), null);
            generator.createStructures(level.registryAccess(), structures, level.structureManager(), proto,
                    level.getStructureManager());
            StructureStart start = proto.getStartForStructure(palm(level));
            return start != null && start.isValid() ? start : null;
        }
    }

    static Structure palm(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(STRUCTURE);
    }

    static DevilPalmPlacement placement(ServerLevel level) {
        return (DevilPalmPlacement) level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET)
                .getOrThrow(SET).placement();
    }

    static List<ChunkPos> candidates(DevilPalmPlacement placement) {
        return candidates(placement, SEED, CELLS);
    }

    static List<ChunkPos> candidates(DevilPalmPlacement placement, long seed, int cells) {
        List<ChunkPos> candidates = new ArrayList<>();
        int half = cells / 2;
        for (int cellX = -half; cellX < half; cellX++) {
            for (int cellZ = -half; cellZ < half; cellZ++) {
                candidates.add(placement.getPotentialStructureChunk(seed,
                        cellX * placement.spacing(), cellZ * placement.spacing()));
            }
        }
        return candidates;
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "d4c_palm_samples")
    public static void onlyPlacementCandidatesSampleBiomes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        World world = World.palms(level, SEED);
        DevilPalmPlacement placement = placement(level);
        int worst = 0;
        int starts = 0;
        for (ChunkPos candidate : candidates(placement)) {
            // the candidate's neighbours: no placement chunk, no sample
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    ChunkPos other = new ChunkPos(candidate.x + dx, candidate.z + dz);
                    int before = world.biomes().samples.get();
                    world.createStructures(level, other);
                    helper.assertTrue(world.biomes().samples.get() == before,
                            "chunk " + other + " next to a candidate took biome samples");
                }
            }
            int before = world.biomes().samples.get();
            if (world.createStructures(level, candidate) != null) {
                starts++;
            }
            worst = Math.max(worst, world.biomes().samples.get() - before);
        }
        helper.assertTrue(worst <= DevilPalmStructure.BIOME_SAMPLES_PER_CANDIDATE,
                "a candidate took " + worst + " biome samples");
        helper.assertTrue(starts > 0, "Setup: no Palm in " + CELLS * CELLS + " candidates of the vanilla Overworld");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "d4c_palm_layout")
    public static void palmStartsAreDeterministicFarApartAndInsideDeserts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        World first = World.palms(level, SEED);
        World second = World.palms(level, SEED);
        DevilPalmPlacement placement = placement(level);
        Structure palm = palm(level);
        int spacing = D4CConfig.palmSpacingChunks();
        int separation = D4CConfig.palmSeparationChunks();
        helper.assertTrue(placement.spacing() == DevilPalmPlacement.cellSpacing(spacing, separation)
                        && placement.separation() == DevilPalmPlacement.cellSeparation(spacing, separation)
                        && placement.spacing() + placement.separation() >= separation
                        && placement.separation() < placement.spacing(),
                "the placement does not follow the config: " + placement.spacing() + "/" + placement.separation()
                        + " for " + spacing + "/" + separation);
        int radius = D4CConfig.palmFootprintRadius();
        // owner: a Palm checks several points around its candidate, so it does not stand on a desert's very edge
        helper.assertTrue(radius > 0, "the configured footprint checks no point around the candidate: " + radius);
        int quartY = QuartPos.fromBlock(first.generator().getSeaLevel());
        Vec3i size = level.getStructureManager().getOrCreate(DevilPalmPiece.TEMPLATE).getSize();
        List<ChunkPos> starts = new ArrayList<>();
        int yielded = 0;
        for (ChunkPos candidate : candidates(placement, SEED, LAYOUT_CELLS)) {
            StructureStart a = first.createStructures(level, candidate);
            StructureStart b = second.createStructures(level, candidate);
            helper.assertTrue((a == null) == (b == null), "the same seed gave different starts at " + candidate);
            // the check locate makes for a chunk not generated yet (StructureCheck: findValidGenerationPoint)
            boolean located = palm.findValidGenerationPoint(new Structure.GenerationContext(level.registryAccess(),
                    first.generator(), first.biomes(), first.random(), level.getStructureManager(), SEED, candidate,
                    level, palm.biomes()::contains)).isPresent();
            helper.assertTrue(located == (a != null), "locate and generation disagree at " + candidate);
            // sampled here, not through the structure's own check: the middle and the footprint's four corners
            int x = candidate.getMiddleBlockX();
            int z = candidate.getMiddleBlockZ();
            boolean footprint = true;
            for (int[] point : new int[][] {{0, 0}, {-1, -1}, {-1, 1}, {1, -1}, {1, 1}}) {
                footprint &= desert(first, palm, x + point[0] * radius, quartY, z + point[1] * radius);
            }
            // the neighbouring cells that come first in row order: west, north-west, north, north-east
            int cellX = Math.floorDiv(candidate.x, placement.spacing());
            int cellZ = Math.floorDiv(candidate.z, placement.spacing());
            boolean earlierDesert = false;
            for (int[] cell : new int[][] {{-1, 0}, {-1, -1}, {0, -1}, {1, -1}}) {
                ChunkPos other = placement.getPotentialStructureChunk(SEED, (cellX + cell[0]) * placement.spacing(),
                        (cellZ + cell[1]) * placement.spacing());
                earlierDesert |= desert(first, palm, other.getMiddleBlockX(), quartY, other.getMiddleBlockZ());
            }
            if (a != null) {
                starts.add(candidate);
                helper.assertTrue(footprint, "a Palm stands where its footprint is not all desert: " + candidate);
                helper.assertTrue(!earlierDesert, "a Palm did not yield to a desert neighbour cell: " + candidate);
                BoundingBox box = a.getBoundingBox();
                helper.assertTrue(box.minX() + size.getX() / 2 == x && box.minZ() + size.getZ() / 2 == z,
                        "a Palm is not centred on its candidate: " + box + " for " + candidate);
            }
            else if (footprint && earlierDesert) {
                yielded++;
            }
            else {
                helper.assertTrue(!footprint, "a candidate whose footprint is all desert and whose earlier neighbours "
                        + "are not holds no Palm: " + candidate);
            }
        }
        int minimum = (separation + 1) * 16;
        for (int i = 0; i < starts.size(); i++) {
            for (int j = i + 1; j < starts.size(); j++) {
                ChunkPos a = starts.get(i);
                ChunkPos b = starts.get(j);
                int dx = Math.abs(a.x - b.x) * 16;
                int dz = Math.abs(a.z - b.z) * 16;
                helper.assertTrue(Math.max(dx, dz) >= minimum,
                        "two Palms within " + minimum + " blocks: " + a + " and " + b);
            }
        }
        helper.assertTrue(!starts.isEmpty(), "Setup: no Palm in the sampled area");
        helper.assertTrue(yielded > 0, "Setup: no candidate in the sampled area had to yield to a neighbour");
        double area = Math.pow(LAYOUT_CELLS * placement.spacing() * 16.0D, 2.0D);
        LogUtils.getLogger().info("Devil's Palm layout: {} starts ({} yielded) in {} candidates over {} x {} blocks, "
                        + "{} per 10000 x 10000", starts.size(), yielded, LAYOUT_CELLS * LAYOUT_CELLS,
                LAYOUT_CELLS * placement.spacing() * 16, LAYOUT_CELLS * placement.spacing() * 16,
                String.format("%.3f", starts.size() * 1.0e8D / area));
        helper.succeed();
    }

    // the rule with a footprint radius (24: the template's corners), whatever the config: every Palm it keeps has desert
    // at the four corners, it keeps no Palm the centre-only rule drops, and it drops some the centre-only rule keeps
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "d4c_palm_footprint")
    public static void aFootprintRadiusKeepsTheCornersInDesert(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        World world = World.palms(level, SEED);
        DevilPalmPlacement placement = placement(level);
        Structure palm = palm(level);
        int radius = 24;
        int seaLevel = world.generator().getSeaLevel();
        int quartY = QuartPos.fromBlock(seaLevel);
        int kept = 0;
        int dropped = 0;
        for (ChunkPos candidate : candidates(placement, SEED, LAYOUT_CELLS)) {
            boolean centre = DevilPalmStructure.isPalm(world.biomes().inner, world.random().sampler(), seaLevel,
                    palm.biomes()::contains, placement, SEED, candidate, 0);
            boolean corners = DevilPalmStructure.isPalm(world.biomes().inner, world.random().sampler(), seaLevel,
                    palm.biomes()::contains, placement, SEED, candidate, radius);
            helper.assertTrue(centre || !corners, "the footprint rule kept a Palm the centre rule drops: " + candidate);
            if (corners) {
                kept++;
                for (int[] point : new int[][] {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}}) {
                    helper.assertTrue(desert(world, palm, candidate.getMiddleBlockX() + point[0] * radius, quartY,
                                    candidate.getMiddleBlockZ() + point[1] * radius),
                            "a Palm's corner (" + point[0] + ", " + point[1] + ") is not desert: " + candidate);
                }
            }
            else if (centre) {
                dropped++;
            }
        }
        helper.assertTrue(kept > 0 && dropped > 0,
                "Setup: the footprint kept " + kept + " and dropped " + dropped + " Palms of the sampled area");
        helper.succeed();
    }

    // the rule on a spread that is no lattice (cells 72 with separation 55, so candidates move inside their cells and
    // negative chunks are not multiples of the spacing): it keeps a candidate exactly when its middle is desert and no
    // earlier neighbouring cell's middle is, and keeps no two within the separation
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "d4c_palm_off_lattice")
    public static void theYieldRuleHoldsOnASpreadThatIsNoLattice(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        World world = World.palms(level, SEED);
        Structure palm = palm(level);
        int separation = 127;
        DevilPalmPlacement placement = new DevilPalmPlacement(placement(level).palmSalt(), 72, separation - 72);
        int seaLevel = world.generator().getSeaLevel();
        int quartY = QuartPos.fromBlock(seaLevel);
        List<ChunkPos> kept = new ArrayList<>();
        int yielded = 0;
        int offGrid = 0;
        for (ChunkPos candidate : candidates(placement, SEED, LAYOUT_CELLS)) {
            if (candidate.x < 0 && Math.floorMod(candidate.x, placement.spacing()) != 0) {
                offGrid++;
            }
            int cellX = Math.floorDiv(candidate.x, placement.spacing());
            int cellZ = Math.floorDiv(candidate.z, placement.spacing());
            boolean earlierDesert = false;
            for (int[] cell : new int[][] {{-1, 0}, {-1, -1}, {0, -1}, {1, -1}}) {
                ChunkPos other = placement.getPotentialStructureChunk(SEED, (cellX + cell[0]) * placement.spacing(),
                        (cellZ + cell[1]) * placement.spacing());
                earlierDesert |= desert(world, palm, other.getMiddleBlockX(), quartY, other.getMiddleBlockZ());
            }
            boolean centre = desert(world, palm, candidate.getMiddleBlockX(), quartY, candidate.getMiddleBlockZ());
            boolean expected = centre && !earlierDesert;
            boolean actual = DevilPalmStructure.isPalm(world.biomes().inner, world.random().sampler(), seaLevel,
                    palm.biomes()::contains, placement, SEED, candidate, 0);
            helper.assertTrue(actual == expected, "the rule gave " + actual + " at " + candidate + " (middle desert "
                    + centre + ", an earlier neighbour desert " + earlierDesert + ")");
            if (actual) {
                kept.add(candidate);
            }
            else if (centre) {
                yielded++;
            }
        }
        for (int i = 0; i < kept.size(); i++) {
            for (int j = i + 1; j < kept.size(); j++) {
                int apart = 16 * Math.max(Math.abs(kept.get(i).x - kept.get(j).x),
                        Math.abs(kept.get(i).z - kept.get(j).z));
                helper.assertTrue(apart >= (separation + 1) * 16,
                        "two Palms " + apart + " blocks apart: " + kept.get(i) + " and " + kept.get(j));
            }
        }
        helper.assertTrue(!kept.isEmpty() && yielded > 0 && offGrid > 0, "Setup: " + kept.size() + " kept, "
                + yielded + " yielded, " + offGrid + " negative candidates off the spacing grid");
        helper.succeed();
    }

    private static boolean desert(World world, Structure palm, int x, int quartY, int z) {
        return palm.biomes().contains(world.biomes().inner.getNoiseBiome(QuartPos.fromBlock(x), quartY,
                QuartPos.fromBlock(z), world.random().sampler()));
    }

    // the first entry rolls once (chance set to 1 here), a second entry into the same Palm rolls nothing
    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_palm_entry")
    public static void theFirstEntryIntoAPalmRollsOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-palm-entry", new net.minecraft.world.phys.Vec3(
                1.5D, 2.0D, 1.5D));
        double chance = D4CConfig.palmAwakenChance();
        D4CConfig.PALM_AWAKEN_CHANCE.set(1.0D);
        try {
            D4CCorpseRegistry.get(level.getServer()).recordFinderPalm(level, player.blockPosition());
            String key = D4CDevilPalms.palmAt(level, player.blockPosition());
            helper.assertTrue(key != null, "the Finder's Palm was not found where it stands");
            D4CDevilPalms.checkEntry(player);
            var power = rotp.core.powersystem.PowerClass.STAND.get(player);
            helper.assertTrue(power != null && power.hasPower(), "the first entry did not awaken a Stand at chance 1");
            helper.assertTrue(!D4CDevilPalms.enter(player, key), "the first entry was not recorded");
        }
        finally {
            D4CConfig.PALM_AWAKEN_CHANCE.set(chance);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "d4c_palm_piece")
    public static void thePalmPieceGivesItsChestThePartsLoot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        BlockPos center = new BlockPos(base.getX() + 9_000, base.getY(), base.getZ() + 9_000);
        DevilPalmPiece piece = new DevilPalmPiece(level.getStructureManager(), center);
        BoundingBox box = piece.getBoundingBox();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                level.setChunkForced(x, z, true);
                level.getChunk(x, z);
            }
        }
        try {
            BlockPos chest = piece.lootChest();
            helper.assertTrue(chest != null, "the Palm template has no trapped chest");
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
                for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                    ChunkPos chunk = new ChunkPos(x, z);
                    BoundingBox chunkBox = new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(),
                            chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight(), chunk.getMaxBlockZ());
                    piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                            level.getRandom(), chunkBox, chunk, center);
                }
            }
            helper.assertTrue(level.getBlockEntity(chest) instanceof RandomizableContainer container
                            && DevilPalmPiece.LOOT.equals(container.getLootTable()),
                    "the Palm's trapped chest did not get the part's loot table");
        }
        finally {
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
                for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                    level.setChunkForced(x, z, false);
                }
            }
        }
        helper.succeed();
    }
}
