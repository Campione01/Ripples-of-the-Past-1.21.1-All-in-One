package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;

import rotp.core.api.stand.StandAwakeningRolls;
import rotp.core.init.ModItems;
import rotp.addons.d4c.world.D4CPalmLocator;
import rotp.addons.d4c.world.DevilPalmPiece;
import rotp.addons.d4c.world.DevilPalmPlacement;
import rotp.addons.d4c.world.DevilPalmStructure;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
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

    private static ItemStack rumor(GameTestHelper helper) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(D4CAddon.id("desert_rumor_map")));
        helper.assertTrue(!stack.isEmpty(), "missing desert rumor map");
        return stack;
    }

    private static ChunkPos locate(ChunkGenerator generator, RandomState random,
            ChunkGeneratorStructureState structures, WorldOptions options, ChunkPos origin, D4CCorpseRegistry registry) {
        return D4CPalmLocator.find(generator, random, structures, options, origin, registry::palmLooted,
                D4CPalmLocator.PREDICTED);
    }

    @GameTest(template = "empty", batch = "d4c_map_placement")
    public static void rumorMatchesPalmSweepAndSkipsLootedStarts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        World world = World.palms(level, SEED);
        DevilPalmPlacement spread = placement(level);
        var palm = (DevilPalmStructure) palm(level);
        int spacing = spread.spacing();
        List<ChunkPos> starts = candidates(spread).stream().filter(chunk -> DevilPalmStructure.isPalm(
                world.biomes(), world.random().sampler(), world.generator().getSeaLevel(), palm.biomes()::contains,
                spread, SEED, chunk, D4CConfig.palmFootprintRadius())).toList();
        helper.assertTrue(!starts.isEmpty(), "no desert start in the synthetic world");
        // Keep the entire eight-ring search inside the independent sweep.
        int x = Math.clamp(Math.floorDiv(starts.getFirst().x, spacing) + 1, -8, 7);
        int z = Math.clamp(Math.floorDiv(starts.getFirst().z, spacing) + 1, -8, 7);
        ChunkPos origin = new ChunkPos(x * spacing + 1, z * spacing + 1);
        var nearby = starts.stream().filter(c -> ring(c, spacing, x, z) <= 8)
                .sorted(java.util.Comparator.comparingInt(c -> ring(c, spacing, x, z))).toList();
        ChunkPos first = nearby.getFirst();
        var options = new WorldOptions(SEED, true, false);
        var registry = D4CCorpseRegistry.get(level.getServer());
        helper.assertTrue(locate(world.generator(), world.random(), world.structures(), options.withStructures(false),
                origin, registry) == null, "a disabled structure world returned a Palm");
        helper.assertTrue(locate(world.generator(), world.random(), World.of(level, SEED, Stream.empty()).structures(),
                options, origin, registry) == null, "a generator without the Palm set returned a Palm");
        ChunkPos hit = locate(world.generator(), world.random(), world.structures(), options, origin, registry);
        helper.assertTrue(first.equals(hit), "expected first-ring Palm " + first + ", got " + hit);
        // The level never generated this desert, so its own structure record overrules the prediction.
        helper.assertTrue(!first.equals(D4CPalmLocator.find(world.generator(), world.random(), world.structures(),
                options, origin, registry::palmLooted, D4CPalmLocator.recorded(level))),
                "a chunk whose structure record holds no Palm was still a destination");
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-map", new Vec3(1.5, 2, 1.5));
        try {
            ItemStack map = DesertRumorMapItem.fill(player, rumor(helper), hit);
            helper.assertTrue(map.is(Items.FILLED_MAP), "rumor did not become a vanilla map");
            var marker = map.get(DataComponents.MAP_DECORATIONS).decorations().get("+");
            var data = MapItem.getSavedData(map, level);
            helper.assertTrue(marker != null && Math.hypot(marker.x() - hit.getMiddleBlockX(),
                    marker.z() - hit.getMiddleBlockZ()) <= 100 && Math.abs(marker.x() - data.centerX) <= (63 << data.scale)
                    && Math.abs(marker.z() - data.centerZ) <= (63 << data.scale), "missing or misplaced area marker");
        }
        finally {
            player.discard();
        }
        helper.assertTrue(level.getChunkSource().getChunkNow(first.x, first.z) == null, "map loaded the Palm");
        BlockPos chest = new DevilPalmPiece(level.getStructureManager(), first.getMiddleBlockPosition(64)).lootChest();
        var loot = level.getServer().reloadableRegistries().getLootTable(DevilPalmPiece.LOOT);
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, chest.getCenter())
                .create(LootContextParamSets.CHEST);
        helper.assertTrue(loot.getRandomItems(params).stream().anyMatch(D4CSaintCorpse::isCorpse),
                "natural Palm did not issue its part");
        var access = level.registryAccess();
        var restored = D4CCorpseRegistry.load(registry.save(new CompoundTag(), access), access);
        ChunkPos next = locate(world.generator(), world.random(), world.structures(), options, origin, restored);
        helper.assertTrue(java.util.Objects.equals(next, nearby.size() > 1 ? nearby.get(1) : null),
                "the saved looted Palm was not skipped");
        helper.assertTrue(next == null || level.getChunkSource().getChunkNow(next.x, next.z) == null,
                "the locator loaded the next Palm");
        helper.succeed();
    }

    private static int ring(ChunkPos chunk, int spacing, int x, int z) {
        return Math.max(Math.abs(Math.floorDiv(chunk.x, spacing) - x), Math.abs(Math.floorDiv(chunk.z, spacing) - z));
    }

    @GameTest(template = "empty", batch = "d4c_map_cap")
    public static void rumorAtRingCapKeepsItemAndExplains(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        World world = World.palms(level, SEED);
        var plains = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        var counting = new CountingBiomeSource(new FixedBiomeSource(plains));
        var generator = new NoiseBasedChunkGenerator(counting,
                level.registryAccess().registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD));
        try (var recording = new D4CRecordingServerPlayer(helper, "d4c-map-cap",
                helper.absoluteVec(new Vec3(1.5, 2, 1.5)))) {
            ItemStack stack = rumor(helper);
            ChunkPos target = locate(generator, world.random(), world.structures(), new WorldOptions(SEED, true, false),
                    recording.player.chunkPosition(), D4CCorpseRegistry.get(level.getServer()));
            helper.assertTrue(target == null && counting.samples.get() == 17 * 17, "search exceeded or missed the cap");
            helper.assertTrue(DesertRumorMapItem.fill(recording.player, stack, target) == stack && stack.getCount() == 1
                    && recording.actionBarMessages().equals(List.of(Component.translatable(
                            "message.rotp_d4c.desert_rumor_map.not_found"))), "the failed search spent the map or gave no hint");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_map_tab")
    public static void theCreativeTabListsTheRumorAfterTheCorpse(GameTestHelper helper) {
        var level = helper.getLevel();
        var tab = ModItems.MAIN_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        var items = tab.getDisplayItems().stream().map(ItemStack::getItem).toList();
        int corpse = D4CSaintCorpse.parts().stream().mapToInt(items::indexOf).max().orElseThrow();
        helper.assertTrue(corpse >= 0 && items.indexOf(rumor(helper).getItem()) == corpse + 1,
                "the rumor map is not right after the last part in the creative tab");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_map_loot")
    public static void pyramidRollsAnUnfilledRumorAtFourPercent(GameTestHelper helper) {
        var level = helper.getLevel();
        var loot = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.DESERT_PYRAMID);
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        var item = rumor(helper).getItem();
        for (float roll : new float[] {Math.nextDown(0.04F), 0.04F}) {
            var drops = loot.getRandomItems(params, new LegacyRandomSource(1L) {
                @Override public float nextFloat() { return roll; }
            });
            helper.assertTrue(drops.stream().filter(stack -> stack.is(item) && !stack.has(DataComponents.MAP_ID))
                    .count() == (roll < 0.04F ? 1 : 0), "wrong pyramid map roll at " + roll);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_map_loot")
    public static void theRumorMapChanceIsASetting(GameTestHelper helper) {
        var setting = D4CCorpseAttractionGameTests.chanceSetting(helper, "devilPalm.rumorMapChance", 0.04);
        try {
            for (float chance : new float[] {0.01F, 0.3F}) {
                setting.set((double) chance);
                helper.assertTrue(pyramidMaps(helper, chance * 0.999F) == 1 && pyramidMaps(helper, chance * 1.001F) == 0,
                        "the pyramid's map does not follow a chance of " + chance);
            }
            setting.set(0.0);
            helper.assertTrue(pyramidMaps(helper, 0) == 0, "a pyramid held a map at chance 0");
            setting.set(1.0);
            helper.assertTrue(pyramidMaps(helper, Math.nextDown(1.0F)) == 1, "a pyramid held no map at chance 1");
        }
        finally {
            setting.set(0.04);
        }
        helper.succeed();
    }

    private static long pyramidMaps(GameTestHelper helper, float roll) {
        var params = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        var item = rumor(helper).getItem();
        return helper.getLevel().getServer().reloadableRegistries().getLootTable(BuiltInLootTables.DESERT_PYRAMID)
                .getRandomItems(params, new LegacyRandomSource(1L) {
                    @Override public float nextFloat() { return roll; }
                }).stream().filter(stack -> stack.is(item)).count();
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

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_finder_bounds")
    public static void finderEntryUsesTheWholeTemplate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos corner = helper.absolutePos(new BlockPos(0, 60, 0));
        Vec3i size = level.getStructureManager().getOrCreate(DevilPalmPiece.TEMPLATE).getSize();
        D4CCorpseRegistry.get(level.getServer()).recordFinderPalm(level, corner);
        String key = level.dimension().location() + "@" + corner.asLong();
        BlockPos middle = corner.offset(size.getX() / 2, 1, size.getZ() / 2);
        BlockPos far = corner.offset(size.getX() - 1, 1, size.getZ() - 1);
        helper.assertTrue(key.equals(D4CDevilPalms.palmAt(level, middle)), "missed the middle");
        helper.assertTrue(key.equals(D4CDevilPalms.palmAt(level, far)), "missed the far corner");
        helper.assertTrue(D4CDevilPalms.palmAt(level, corner.offset(-10, 1, -10)) == null,
                "outside the template counted as entry");
        helper.succeed();
    }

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
            helper.assertTrue(StandAwakeningRolls.hasRolled(player, D4CDevilPalms.AWAKENING), "the first entry was not recorded");
        }
        finally {
            D4CConfig.PALM_AWAKEN_CHANCE.set(chance);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_palm_unfinished")
    public static void theScanWaitsForNoLandAndRollsOnceThePalmIsThere(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-palm-made", new Vec3(1.5D, 2.0D, 1.5D));
        double chance = D4CConfig.palmAwakenChance();
        D4CConfig.PALM_AWAKEN_CHANCE.set(1.0D);
        Structure palm = palm(level);
        var here = level.getChunkAt(player.blockPosition());
        var starts = Map.copyOf(here.getAllStarts());
        ChunkPos far = new ChunkPos(200_000, 200_000);
        try (UnfinishedChunk unfinished = new UnfinishedChunk(level, far)) {
            helper.assertTrue(D4CDevilPalms.palmAt(level, far.getWorldPosition().above(64)) == null && unfinished.isUntouched(),
                    "the scan waited for the chunk it asked about: " + unfinished.chunk.getPersistedStatus());

            here.addReferenceForStructure(palm, far.toLong());
            D4CDevilPalms.checkEntry(player);
            helper.assertTrue(unfinished.isUntouched(),
                    "the scan waited for the chunk in which a Palm begins: " + unfinished.chunk.getPersistedStatus());
            helper.assertTrue(!StandAwakeningRolls.hasRolled(player, D4CDevilPalms.AWAKENING),
                    "land that is not made yet used up the one attempt");
            here.getReferencesForStructure(palm).remove(far.toLong());

            here.setStartForStructure(palm, new StructureStart(palm, here.getPos(), 0, new PiecesContainer(
                    List.of(new DevilPalmPiece(level.getStructureManager(), player.blockPosition().below())))));
            here.addReferenceForStructure(palm, here.getPos().toLong());
            D4CDevilPalms.checkEntry(player);
            var power = rotp.core.powersystem.PowerClass.STAND.get(player);
            helper.assertTrue(StandAwakeningRolls.hasRolled(player, D4CDevilPalms.AWAKENING) && power != null && power.hasPower(),
                    "the first entry into a natural Palm that is made did not awaken a Stand at chance 1");
        }
        finally {
            here.setAllStarts(starts);
            here.getReferencesForStructure(palm).remove(far.toLong());
            here.getReferencesForStructure(palm).remove(here.getPos().toLong());
            D4CConfig.PALM_AWAKEN_CHANCE.set(chance);
            player.discard();
        }
        helper.succeed();
    }

    /** A chunk with a ticket of which nothing is made yet, as those ahead of a fast flier are. */
    static final class UnfinishedChunk implements AutoCloseable {
        final ChunkAccess chunk;
        private final ServerLevel level;

        UnfinishedChunk(ServerLevel level, ChunkPos pos) {
            this.level = level;
            // Not setChunkForced, which waits for the finished chunk itself.
            level.getChunkSource().addRegionTicket(TicketType.FORCED, pos, 0, pos);
            chunk = level.getChunk(pos.x, pos.z, ChunkStatus.EMPTY, true);
            if (!isUntouched()) {
                throw new IllegalStateException("setup: the chunk is made already: " + chunk.getPersistedStatus());
            }
        }

        boolean isUntouched() {
            return !chunk.getPersistedStatus().isOrAfter(ChunkStatus.STRUCTURE_STARTS);
        }

        @Override
        public void close() {
            level.getChunkSource().removeRegionTicket(TicketType.FORCED, chunk.getPos(), 0, chunk.getPos());
        }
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
