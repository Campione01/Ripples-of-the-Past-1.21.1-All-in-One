package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RokakakaDensityEvidenceGameTests {
    private static final long[] SEEDS = {7_310_773L, 1L, 20_261_125L, -4_172_144_997_902_289_642L};

    private RokakakaDensityEvidenceGameTests() {}

    record World(long seed, NoiseBasedChunkGenerator generator, RandomState random) {
        static World create(ServerLevel level, long seed) {
            var registry = level.registryAccess();
            var preset = registry.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                    .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD);
            var noise = registry.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
            var generator = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(preset), noise);
            return new World(seed, generator, RandomState.create(noise.value(), registry.lookupOrThrow(Registries.NOISE), seed));
        }
    }

    // Test-only structure for a fresh vanilla preset. It calls the site's terrain code through Structure.generate,
    // including vanilla's final height-dependent biome check, without altering the live generator identity.
    private static final class Sample extends Structure {
        final RokakakaStructure site;
        final SitePlacement spread;

        Sample(RokakakaStructure site, SitePlacement spread) {
            super(site.getModifiedStructureSettings());
            this.site = site;
            this.spread = spread;
        }

        @Override
        protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
            return site.terrain(context, spread);
        }

        @Override
        public StructureType<?> type() {
            return site.type();
        }

        boolean starts(ServerLevel level, World world, ChunkPos chunk) {
            return generate(level.registryAccess(), world.generator(), world.generator().getBiomeSource(), world.random(),
                    level.getStructureManager(), world.seed(), chunk, 0, level, site.biomes()::contains).isValid();
        }
    }

    @GameTest(template = "empty", batch = "rokakaka_density", timeoutTicks = 24000)
    public static void vanillaOverworldSiteDensities(GameTestHelper helper) {
        var worlds = new ArrayList<World>();
        for (long seed : SEEDS) worlds.add(World.create(helper.getLevel(), seed));
        var failures = new ArrayList<String>();
        measure(helper, worlds, Sites.Kind.WALL_EYES, 0.30, 0.50, failures);
        measure(helper, worlds, Sites.Kind.GROVE, 0.20, 0.40, failures);
        measure(helper, worlds, Sites.Kind.LAB, 0.15, 0.30, failures);
        helper.assertTrue(failures.isEmpty(), "Outside the default density bands: " + failures);
        helper.succeed();
    }

    private static void measure(GameTestHelper helper, List<World> worlds, Sites.Kind kind,
            double lower, double upper, List<String> failures) {
        var level = helper.getLevel();
        SitePlacement spread = RokakakaConfigUnitTests.placement(level, kind);
        var site = RokakakaConfigUnitTests.structure(level, kind);
        double actual = density(helper, worlds, new Sample(site, spread));
        if (actual >= lower && actual <= upper) return;

        failures.add(kind.path + "=" + format(actual));
    }

    private static double density(GameTestHelper helper, List<World> worlds, Sample sample) {
        SitePlacement spread = sample.spread;
        int cells = Math.clamp(90_000 / (16 * spread.spacing()), 2, 100);
        int width = cells * 16 * spread.spacing();
        double area = width * (double) width / 100_000_000.0;
        int count = 0;
        for (World world : worlds) {
            List<ChunkPos> starts = new ArrayList<>();
            int closest = Integer.MAX_VALUE;
            for (int x = 0; x < cells; x++) {
                for (int z = 0; z < cells; z++) {
                    ChunkPos next = spread.candidate(world.seed(), x - cells / 2, z - cells / 2);
                    if (!sample.starts(helper.getLevel(), world, next)) continue;
                    for (ChunkPos other : starts) {
                        int distance = Math.max(Math.abs(next.x - other.x), Math.abs(next.z - other.z));
                        closest = Math.min(closest, distance);
                    }
                    starts.add(next);
                }
            }
            helper.assertTrue(closest >= spread.minimum, spread.kind + " minimum separation failed at seed " + world.seed());
            count += starts.size();
            LogUtils.getLogger().info("Rokakaka {} seed {}: {} starts over {} x {} blocks, density {}, closest {} blocks",
                    spread.kind.path, world.seed(), starts.size(), width, width, format(starts.size() / area),
                    closest == Integer.MAX_VALUE ? "n/a" : Integer.toString(closest * 16));
        }
        double mean = count / (worlds.size() * area);
        LogUtils.getLogger().info("Rokakaka {}: {}/{} cell, radius {}, {} starts, {} seeds, mean {} per 10000 x 10000",
                spread.kind.path, spread.spacing(), spread.separation(), spread.footprint, count, worlds.size(), format(mean));
        return mean;
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
