package rotp.addons.d4c;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.mojang.logging.LogUtils;

import rotp.addons.d4c.D4CDevilPalmGameTests.World;
import rotp.addons.d4c.world.DevilPalmPlacement;
import rotp.addons.d4c.world.DevilPalmStructure;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Evidence runs for the natural Devil's Palms (R773 corpse B). They log the vanilla Overworld's desert spans, the Palms
 * per 10000 x 10000 blocks for several settings and seeds (also on stretched biomes) and through the real structure
 * stage per seed, and an A/B timing of the vanilla structure stage with and without the Palm set.
 *
 * <p>The seeded runs take about 10 seconds together (measured 2026-12-12) and run in every build, so the evidence code
 * keeps working. The timing runs only when the environment variable {@code ROTP_D4C_PALM_EVIDENCE} is {@code true}, and
 * passes at once otherwise: it takes about 36 seconds, and its wall times mean something only on an otherwise idle
 * machine, not beside a parallel build. The Palms' rules are checked in {@link D4CDevilPalmGameTests}.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CDevilPalmEvidenceGameTests {
    private D4CDevilPalmEvidenceGameTests() {}

    private static boolean timed() {
        return "true".equals(System.getenv("ROTP_D4C_PALM_EVIDENCE"));
    }

    // desert regions of the vanilla Overworld on a 64-block grid over 40000 x 40000 blocks, as 4-connected components
    @GameTest(template = "empty", timeoutTicks = 12000, batch = "d4c_palm_evidence_spans")
    public static void vanillaDesertSpans(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        World world = World.palms(level, D4CDevilPalmGameTests.SEED);
        Structure palm = D4CDevilPalmGameTests.palm(level);
        int step = 64;
        int size = 625;
        int origin = -size * step / 2;
        boolean[] desert = new boolean[size * size];
        int quartY = QuartPos.fromBlock(world.generator().getSeaLevel());
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                Holder<Biome> biome = world.biomes().inner.getNoiseBiome(QuartPos.fromBlock(origin + i * step), quartY,
                        QuartPos.fromBlock(origin + j * step), world.random().sampler());
                desert[i * size + j] = palm.biomes().contains(biome);
            }
        }
        int[] parent = new int[size * size];
        for (int k = 0; k < parent.length; k++) {
            parent[k] = k;
        }
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                int k = i * size + j;
                if (!desert[k]) {
                    continue;
                }
                if (i + 1 < size && desert[k + size]) {
                    union(parent, k, k + size);
                }
                if (j + 1 < size && desert[k + 1]) {
                    union(parent, k, k + 1);
                }
            }
        }
        java.util.Map<Integer, int[]> boxes = new java.util.HashMap<>();
        int desertCells = 0;
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                int k = i * size + j;
                if (!desert[k]) {
                    continue;
                }
                desertCells++;
                int row = i;
                int column = j;
                int[] box = boxes.computeIfAbsent(find(parent, k), key -> new int[] {row, row, column, column, 0});
                box[0] = Math.min(box[0], i);
                box[1] = Math.max(box[1], i);
                box[2] = Math.min(box[2], j);
                box[3] = Math.max(box[3], j);
                box[4]++;
            }
        }
        List<Integer> spans = new ArrayList<>();
        for (int[] box : boxes.values()) {
            if (box[4] >= 4) {
                spans.add((Math.max(box[1] - box[0], box[3] - box[2]) + 1) * step);
            }
        }
        int[] sorted = spans.stream().mapToInt(Integer::intValue).sorted().toArray();
        LogUtils.getLogger().info("Devil's Palm evidence, vanilla desert spans: {} regions of 4+ cells, desert share "
                        + "{}%, span median {} p90 {} p95 {} max {} blocks",
                sorted.length, String.format("%.2f", desertCells * 100.0D / desert.length),
                pct(sorted, 50), pct(sorted, 90), pct(sorted, 95), sorted.length > 0 ? sorted[sorted.length - 1] : 0);
        helper.succeed();
    }

    // time of the vanilla structure stage over the same chunks, all Overworld sets with and without the Palm set,
    // interleaved; per chunk the minimum of the rounds
    @GameTest(template = "empty", timeoutTicks = 24000, batch = "d4c_palm_evidence_timing", required = false)
    public static void structureStageTimingWithAndWithoutPalms(GameTestHelper helper) {
        if (!timed()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var sets = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        List<Holder<StructureSet>> without = sets.holders()
                .filter(holder -> !holder.is(D4CDevilPalmGameTests.SET)).map(holder -> (Holder<StructureSet>) holder)
                .toList();
        List<Holder<StructureSet>> with = sets.holders().map(holder -> (Holder<StructureSet>) holder).toList();
        DevilPalmPlacement placement = D4CDevilPalmGameTests.placement(level);
        // a 24 x 24 chunk square around the first candidate whose footprint passes, so a Palm start is in it
        ChunkPos center = null;
        World probe = World.palms(level, D4CDevilPalmGameTests.SEED);
        for (ChunkPos candidate : D4CDevilPalmGameTests.candidates(placement)) {
            if (probe.createStructures(level, candidate) != null) {
                center = candidate;
                break;
            }
        }
        helper.assertTrue(center != null, "Setup: no Palm start to time around");
        // one whole candidate cell around it: every chunk once, so the candidates' cost is spread as in a real world
        int half = placement.spacing() / 2;
        List<ChunkPos> chunks = new ArrayList<>();
        int candidates = 0;
        for (int dx = -half; dx < placement.spacing() - half; dx++) {
            for (int dz = -half; dz < placement.spacing() - half; dz++) {
                ChunkPos chunk = new ChunkPos(center.x + dx, center.z + dz);
                chunks.add(chunk);
                if (placement.getPotentialStructureChunk(D4CDevilPalmGameTests.SEED, chunk.x, chunk.z).equals(chunk)) {
                    candidates++;
                }
            }
        }
        // wall time per chunk (Windows thread CPU time only moves in scheduler ticks of about 15 ms); the first round
        // warms up and is not counted, each chunk keeps its least time of the rest
        int rounds = 11;
        long[][] on = new long[chunks.size()][rounds];
        long[][] off = new long[chunks.size()][rounds];
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        long onCpu = 0;
        long offCpu = 0;
        for (int round = -1; round < rounds; round++) {
            for (int pass = 0; pass < 2; pass++) {
                boolean palms = (round + pass) % 2 == 0;
                World world = World.of(level, D4CDevilPalmGameTests.SEED, (palms ? with : without).stream());
                long cpu = threads.getCurrentThreadCpuTime();
                for (int c = 0; c < chunks.size(); c++) {
                    long start = System.nanoTime();
                    world.createStructures(level, chunks.get(c));
                    long spent = System.nanoTime() - start;
                    if (round >= 0) {
                        (palms ? on : off)[c][round] = spent;
                    }
                }
                if (round >= 0) {
                    cpu = threads.getCurrentThreadCpuTime() - cpu;
                    if (palms) {
                        onCpu += cpu;
                    }
                    else {
                        offCpu += cpu;
                    }
                }
            }
        }
        long onSum = 0;
        long offSum = 0;
        for (int c = 0; c < chunks.size(); c++) {
            onSum += Arrays.stream(on[c]).min().orElse(0);
            offSum += Arrays.stream(off[c]).min().orElse(0);
        }
        LogUtils.getLogger().info("Devil's Palm evidence, structure stage per chunk (least wall time of {} interleaved "
                        + "rounds after a warm-up, {} chunks around {}, {} Palm candidates among them): with Palms {} us, "
                        + "without {} us, difference {} us; thread CPU over all rounds with {} ms, without {} ms",
                rounds, chunks.size(), center, candidates, String.format("%.2f", onSum / 1000.0D / chunks.size()),
                String.format("%.2f", offSum / 1000.0D / chunks.size()),
                String.format("%.2f", (onSum - offSum) / 1000.0D / chunks.size()),
                onCpu / 1_000_000L, offCpu / 1_000_000L);
        // the two parts the Palm set adds, timed alone: the placement check every chunk makes, and a candidate's
        // generation point (biome samples, neighbours, height); best of 5 runs each
        World palms = World.palms(level, D4CDevilPalmGameTests.SEED);
        Structure palm = D4CDevilPalmGameTests.palm(level);
        long bestCheck = Long.MAX_VALUE;
        int hits = 0;
        for (int run = 0; run < 5; run++) {
            long start = System.nanoTime();
            hits = 0;
            for (int x = -500; x < 500; x++) {
                for (int z = -500; z < 500; z++) {
                    if (placement.isStructureChunk(palms.structures(), x, z)) {
                        hits++;
                    }
                }
            }
            bestCheck = Math.min(bestCheck, System.nanoTime() - start);
        }
        List<ChunkPos> sample = D4CDevilPalmGameTests.candidates(placement, D4CDevilPalmGameTests.SEED, 40);
        long bestPoint = Long.MAX_VALUE;
        for (int run = 0; run < 5; run++) {
            int before = palms.biomes().samples.get();
            long start = System.nanoTime();
            for (ChunkPos candidate : sample) {
                palm.findValidGenerationPoint(new Structure.GenerationContext(level.registryAccess(),
                        palms.generator(), palms.biomes(), palms.random(), level.getStructureManager(),
                        D4CDevilPalmGameTests.SEED, candidate, level, palm.biomes()::contains));
            }
            bestPoint = Math.min(bestPoint, System.nanoTime() - start);
            if (run == 0) {
                LogUtils.getLogger().info("Devil's Palm evidence, {} candidates took {} biome samples ({} per "
                                + "candidate)", sample.size(), palms.biomes().samples.get() - before,
                        String.format("%.2f", (palms.biomes().samples.get() - before) / (double) sample.size()));
            }
        }
        double checkNs = bestCheck / 1.0e6D;
        double pointUs = bestPoint / 1000.0D / sample.size();
        LogUtils.getLogger().info("Devil's Palm evidence, parts alone: placement check {} ns per chunk ({} candidates "
                        + "in 1000000 chunks), generation point {} us per candidate; together {} us per chunk",
                String.format("%.1f", checkNs), hits, String.format("%.1f", pointUs),
                String.format("%.3f", checkNs / 1000.0D + pointUs * hits / 1.0e6D));
        helper.succeed();
    }

    static final long[] SEEDS = {D4CDevilPalmGameTests.SEED, 1L, 20_261_125L, -4_172_144_997_902_289_642L};

    // the Palm rule run directly on the vanilla Overworld's biome source (or a stretched copy) for several settings and
    // seeds, over about 90000 x 90000 blocks each: Palms per 10000 x 10000 blocks and the closest two (Chebyshev, blocks)
    @GameTest(template = "empty", timeoutTicks = 24000, batch = "d4c_palm_evidence_tune")
    public static void palmDensityBySettings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Structure palm = D4CDevilPalmGameTests.palm(level);
        int salt = D4CDevilPalmGameTests.placement(level).palmSalt();
        // spacing, separation, footprint radius (blocks), biome scale (vanilla biomes stretched this many times: a
        // model of a generator with larger climate zones, as ReTerraForged's)
        int[][] settings = {
                {64, 127, 0, 1}, {64, 127, 8, 1}, {64, 127, 12, 1}, {64, 127, 16, 1}, {64, 127, 24, 1},
                {64, 127, 0, 3}, {64, 127, 8, 3}, {64, 127, 12, 3}, {64, 127, 16, 3},
                {64, 127, 0, 6}, {64, 127, 8, 6}, {64, 127, 12, 6}, {64, 127, 16, 6}};
        World[] worlds = new World[SEEDS.length];
        for (int s = 0; s < SEEDS.length; s++) {
            worlds[s] = World.palms(level, SEEDS[s]);
        }
        for (int[] setting : settings) {
            DevilPalmPlacement placement = new DevilPalmPlacement(salt,
                    DevilPalmPlacement.cellSpacing(setting[0], setting[1]),
                    DevilPalmPlacement.cellSeparation(setting[0], setting[1]));
            int cells = 90_000 / (placement.spacing() * 16);
            int[] counts = new int[SEEDS.length];
            int closest = Integer.MAX_VALUE;
            for (int s = 0; s < SEEDS.length; s++) {
                World world = worlds[s];
                Scaled biomes = new Scaled(world.biomes().inner, setting[3]);
                List<ChunkPos> spots = new ArrayList<>();
                for (ChunkPos candidate : D4CDevilPalmGameTests.candidates(placement, SEEDS[s], cells)) {
                    if (DevilPalmStructure.isPalm(biomes, world.random().sampler(), world.generator().getSeaLevel(),
                            palm.biomes()::contains, placement, SEEDS[s], candidate, setting[2])) {
                        spots.add(candidate);
                    }
                }
                counts[s] = spots.size();
                for (int i = 0; i < spots.size(); i++) {
                    for (int j = i + 1; j < spots.size(); j++) {
                        closest = Math.min(closest, 16 * Math.max(Math.abs(spots.get(i).x - spots.get(j).x),
                                Math.abs(spots.get(i).z - spots.get(j).z)));
                    }
                }
            }
            double units = Math.pow(cells * placement.spacing() * 16.0D, 2.0D) / 1.0e8D;
            StringBuilder perSeed = new StringBuilder();
            int total = 0;
            for (int s = 0; s < SEEDS.length; s++) {
                total += counts[s];
                perSeed.append(String.format(" %d:%.2f", SEEDS[s], counts[s] / units));
            }
            LogUtils.getLogger().info("Devil's Palm evidence, tune spacing {} separation {} (cells {}/{}) footprint {} "
                            + "biome scale {}: {} Palms over {} seeds x {} units, mean {} per 10000 x 10000;{}; "
                            + "closest {}",
                    setting[0], setting[1], placement.spacing(), placement.separation(), setting[2], setting[3], total,
                    SEEDS.length, String.format("%.1f", units), String.format("%.2f", total / units / SEEDS.length),
                    perSeed, closest == Integer.MAX_VALUE ? "-" : closest);
        }
        helper.succeed();
    }

    // the real structure stage with the configured Palm set over about 90000 x 90000 blocks per seed
    @GameTest(template = "empty", timeoutTicks = 24000, batch = "d4c_palm_evidence_count")
    public static void palmCountPerSeed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DevilPalmPlacement placement = D4CDevilPalmGameTests.placement(level);
        int cells = 90_000 / (placement.spacing() * 16);
        double units = Math.pow(cells * placement.spacing() * 16.0D, 2.0D) / 1.0e8D;
        int total = 0;
        for (long seed : SEEDS) {
            World world = World.palms(level, seed);
            List<int[]> centers = new ArrayList<>();
            for (ChunkPos candidate : D4CDevilPalmGameTests.candidates(placement, seed, cells)) {
                var start = world.createStructures(level, candidate);
                if (start != null) {
                    centers.add(new int[] {candidate.getMiddleBlockX(), candidate.getMiddleBlockZ()});
                }
            }
            int closest = Integer.MAX_VALUE;
            for (int i = 0; i < centers.size(); i++) {
                for (int j = i + 1; j < centers.size(); j++) {
                    closest = Math.min(closest, Math.max(Math.abs(centers.get(i)[0] - centers.get(j)[0]),
                            Math.abs(centers.get(i)[1] - centers.get(j)[1])));
                }
            }
            total += centers.size();
            LogUtils.getLogger().info("Devil's Palm evidence, count seed {}: {} Palms in {} candidates over {} x {} "
                            + "blocks, {} per 10000 x 10000, closest two {} blocks apart (Chebyshev)",
                    seed, centers.size(), cells * cells, cells * placement.spacing() * 16,
                    cells * placement.spacing() * 16, String.format("%.2f", centers.size() / units),
                    closest == Integer.MAX_VALUE ? "-" : closest);
        }
        LogUtils.getLogger().info("Devil's Palm evidence, count mean over {} seeds: {} per 10000 x 10000 (spacing {} "
                        + "cell separation {} footprint {})", SEEDS.length,
                String.format("%.2f", total / units / SEEDS.length), placement.spacing(), placement.separation(),
                D4CConfig.palmFootprintRadius());
        helper.succeed();
    }

    /** A biome source that answers for (x / scale, z / scale): the same biomes, regions scale times wider. */
    static final class Scaled extends net.minecraft.world.level.biome.BiomeSource {
        final net.minecraft.world.level.biome.BiomeSource inner;
        final int scale;

        Scaled(net.minecraft.world.level.biome.BiomeSource inner, int scale) {
            this.inner = inner;
            this.scale = scale;
        }

        @Override
        protected com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.biome.BiomeSource> codec() {
            return com.mojang.serialization.MapCodec.unit(this);
        }

        @Override
        protected java.util.stream.Stream<Holder<Biome>> collectPossibleBiomes() {
            return inner.possibleBiomes().stream();
        }

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z, net.minecraft.world.level.biome.Climate.Sampler sampler) {
            return inner.getNoiseBiome(Math.floorDiv(x, scale), y, Math.floorDiv(z, scale), sampler);
        }
    }

    private static int pct(int[] sorted, int percent) {
        return sorted.length == 0 ? 0 : sorted[Math.min(sorted.length - 1, sorted.length * percent / 100)];
    }

    private static int find(int[] parent, int k) {
        while (parent[k] != k) {
            parent[k] = parent[parent[k]];
            k = parent[k];
        }
        return k;
    }

    private static void union(int[] parent, int a, int b) {
        parent[find(parent, a)] = find(parent, b);
    }

}
