package rotp.addons.spin.cholla;

import java.util.LinkedHashSet;
import java.util.Set;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.ChollaWorldgenConfig;

public final class ChollaPatchFeature extends Feature<NoneFeatureConfiguration> {
    private static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME, SpinAddon.id("has_feature/cholla_cactus"));
    private static final int WRITE_MARGIN = SectionPos.sectionToBlockCoord(
            ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES).blockStateWriteRadius());

    private ChollaPatchFeature() {
        // Every world decodes this feature before its biome modifiers and its chunks ask for the settings.
        super(Codec.unit(() -> {
            ChollaWorldgenConfig.openWorld();
            return NoneFeatureConfiguration.INSTANCE;
        }));
    }

    public static void register(IEventBus bus) {
        DeferredRegister<Feature<?>> features = DeferredRegister.create(Registries.FEATURE, SpinAddon.MOD_ID);
        features.register("cholla_cactus_patch", ChollaPatchFeature::new);
        features.register(bus);
        SpinAddon.BIOME_MODIFIERS.register("cholla_cactus_spawns", () -> Natural.CODEC);
    }

    private static boolean eligible(Holder<Biome> biome) {
        String id = biome.unwrapKey().map(key -> key.location().toString()).orElse("");
        if (ChollaWorldgenConfig.BIOME_ID_DENYLIST.get().contains(id)) return false;
        return biome.is(HABITAT) || ChollaWorldgenConfig.BIOME_ID_ALLOWLIST.get().contains(id);
    }

    private record Natural(Holder<PlacedFeature> feature) implements BiomeModifier {
        private static final MapCodec<Natural> CODEC = PlacedFeature.CODEC.fieldOf("feature").xmap(Natural::new, Natural::feature);

        @Override
        public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
            if (phase == Phase.ADD && ChollaWorldgenConfig.ENABLED.get() && eligible(biome)) {
                builder.getGenerationSettings().addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, feature);
            }
        }

        @Override
        public MapCodec<? extends BiomeModifier> codec() {
            return CODEC;
        }
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        if (!ChollaWorldgenConfig.ENABLED.get()) return false;
        WorldGenLevel level = context.level();
        ChunkPos chunk = level instanceof WorldGenRegion region ? region.getCenter() : new ChunkPos(context.origin());
        ChunkPos palm = DevilPalmCholla.nearbyStart(level, chunk);
        if (palm != null) return DevilPalmCholla.place(level, chunk, palm);

        // Keep the roll independent of the order in which other features consume the decoration RNG.
        long seed = RandomSupport.mixStafford13(level.getSeed() ^ chunk.toLong() ^ RandomSupport.GOLDEN_RATIO_64);
        if (Long.remainderUnsigned(seed, ChollaWorldgenConfig.PATCH_RARITY_CHUNKS.get()) != 0) return false;
        return ordinaryPatch(level, chunk, RandomSource.create(seed));
    }

    private static boolean ordinaryPatch(WorldGenLevel level, ChunkPos chunk, RandomSource random) {
        BlockState plant = ChollaContent.CACTUS.get().defaultBlockState();
        int min = ChollaWorldgenConfig.PLANTS_PER_PATCH_MIN.get();
        int target = random.nextIntBetweenInclusive(min, Math.max(min, ChollaWorldgenConfig.PLANTS_PER_PATCH_MAX.get()));
        int spread = ChollaWorldgenConfig.PATCH_XZ_SPREAD.get();
        int tries = ChollaWorldgenConfig.TRIES.get();
        double threshold = ChollaWorldgenConfig.NOISE_THRESHOLD.get();
        SimplexNoise noise = new SimplexNoise(RandomSource.create(level.getSeed()));
        Set<BlockPos> sites = new LinkedHashSet<>();
        BlockPos first = null;
        for (int i = 0; i < tries && sites.size() < target; i++) {
            int x;
            int z;
            if (first == null) {
                // Sample several local pockets within the winning chunk, with no second chunk-wide roll.
                x = chunk.getBlockX(random.nextInt(SectionPos.SECTION_SIZE));
                z = chunk.getBlockZ(random.nextInt(SectionPos.SECTION_SIZE));
                if (threshold > -1.0 && noise.getValue(x, z) < threshold) continue;
            } else {
                x = coordinate(random, first.getX(), spread, chunk.getMinBlockX(), chunk.getMaxBlockX());
                z = coordinate(random, first.getZ(), spread, chunk.getMinBlockZ(), chunk.getMaxBlockZ());
            }
            BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (first != null && Math.abs(pos.getY() - first.getY()) > ChollaWorldgenConfig.PATCH_Y_SPREAD.get()) continue;
            if (sites.contains(pos) || !canPlant(level, pos, plant, false)) continue;
            if (first == null) first = pos;
            sites.add(pos);
        }

        if (sites.size() < min) return false;
        boolean placed = false;
        for (BlockPos pos : sites) {
            placed |= level.setBlock(pos, plant, Block.UPDATE_CLIENTS);
        }
        return placed;
    }

    static boolean canPlant(WorldGenLevel level, BlockPos pos, BlockState plant, boolean byPalm) {
        if (level.isOutsideBuildHeight(pos) || !level.ensureCanWrite(pos)
                || !level.isEmptyBlock(pos) || !plant.canSurvive(level, pos)) return false;
        // BiomeManager can choose a quart from the next chunk at either edge. FEATURES only has BIOMES
        // for its 3 x 3 writable area, even though it can read structure starts farther away.
        if (level instanceof WorldGenRegion region) {
            ChunkPos center = region.getCenter();
            int margin = WRITE_MARGIN - QuartPos.SIZE / 2;
            if (pos.getX() < center.getMinBlockX() - margin || pos.getX() > center.getMaxBlockX() + margin
                    || pos.getZ() < center.getMinBlockZ() - margin || pos.getZ() > center.getMaxBlockZ() + margin) return false;
        }
        Holder<Biome> biome = level.getBiome(pos);
        return (byPalm ? eligibleDesert(biome) : eligible(biome)) && enoughLight(level, pos);
    }

    static boolean eligibleDesert(Holder<Biome> biome) {
        return biome.is(Tags.Biomes.IS_DESERT) && eligible(biome);
    }

    private static int coordinate(RandomSource random, int center, int spread, int chunkMin, int chunkMax) {
        return random.nextIntBetweenInclusive(Math.max(center - spread, chunkMin - WRITE_MARGIN),
                Math.min(center + spread, chunkMax + WRITE_MARGIN));
    }

    private static boolean enoughLight(WorldGenLevel level, BlockPos pos) {
        // FEATURES runs before INITIALIZE_LIGHT. Use the primed heightmaps and vertical skylight attenuation.
        int minimum = ChollaWorldgenConfig.MIN_LIGHT.get();
        if (minimum == 0) return true;
        if (!level.dimensionType().hasSkyLight()) return false;
        int light = level.getMaxLightLevel();
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
        for (BlockPos above = pos.above(); above.getY() < top; above = above.above()) {
            light -= level.getBlockState(above).getLightBlock(level, above);
            if (light < minimum) return false;
        }
        return true;
    }
}
