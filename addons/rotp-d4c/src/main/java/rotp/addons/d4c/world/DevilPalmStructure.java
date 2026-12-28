package rotp.addons.d4c.world;

import java.util.Optional;
import java.util.function.Predicate;

import com.mojang.serialization.MapCodec;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * A natural Devil's Palm (R773 corpse design, section 9; owner: about one or two per 10000 x 10000 blocks, never twice
 * in one desert or a neighbouring one, lightweight). Only a placement chunk ({@link DevilPalmPlacement}) reaches this
 * class. There it samples, through the generation context only: the chunk's middle (most candidates stop here), the
 * footprint's {@value #FOOTPRINT_SAMPLES} corners, and the middles of the {@value #EARLIER_SAMPLES} neighbouring cells'
 * candidates that come first in row order (west, north-west, north, north-east): if any of them is desert this one
 * yields, so two neighbouring candidates are never both Palms. Then one surface height; the vanilla start check adds
 * one biome sample. Nothing else, no level, no shared state.
 */
public final class DevilPalmStructure extends Structure {
    public static final MapCodec<DevilPalmStructure> CODEC = simpleCodec(DevilPalmStructure::new);
    public static final ResourceKey<StructureSet> SET = ResourceKey.create(Registries.STRUCTURE_SET,
            D4CAddon.id("devil_palm"));
    private static final int[][] EARLIER = {{-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    public static final int FOOTPRINT_SAMPLES = 4;
    public static final int EARLIER_SAMPLES = 4;
    // the middle, and the vanilla start check (Structure.isValidBiome)
    public static final int BIOME_SAMPLES_PER_CANDIDATE = 1 + FOOTPRINT_SAMPLES + EARLIER_SAMPLES + 1;

    // read once when the datapack is loaded, before any worldgen thread runs: no config read at worldgen
    private final int footprintRadius;

    public DevilPalmStructure(StructureSettings settings) {
        super(settings);
        this.footprintRadius = D4CConfig.palmFootprintRadius();
    }

    int footprintRadius() {
        return footprintRadius;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        StructureSet set = context.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(SET);
        if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement spread)) {
            return Optional.empty();
        }
        ChunkPos chunk = context.chunkPos();
        if (!isPalm(context.biomeSource(), context.randomState().sampler(), context.chunkGenerator().getSeaLevel(),
                biomes()::contains, spread, context.seed(), chunk, footprintRadius)) {
            return Optional.empty();
        }
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        int y = context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(), context.randomState());
        BlockPos center = new BlockPos(x, y, z);
        return Optional.of(new GenerationStub(center, builder -> builder.addPiece(
                new DevilPalmPiece(context.structureTemplateManager(), center))));
    }

    /**
     * Whether the candidate {@code chunk} of {@code spread} holds a Palm: its middle and its footprint's corners are in
     * the given biomes, and the middle of no earlier neighbouring cell's candidate is.
     */
    public static boolean isPalm(BiomeSource biomes, Climate.Sampler sampler, int y, Predicate<Holder<Biome>> desert,
            RandomSpreadStructurePlacement spread, long seed, ChunkPos chunk, int footprintRadius) {
        int quartY = QuartPos.fromBlock(y);
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        if (!desert(biomes, sampler, x, quartY, z, desert)) {
            return false;
        }
        if (footprintRadius > 0) {
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dz = -1; dz <= 1; dz += 2) {
                    if (!desert(biomes, sampler, x + dx * footprintRadius, quartY, z + dz * footprintRadius, desert)) {
                        return false;
                    }
                }
            }
        }
        int spacing = spread.spacing();
        int cellX = Math.floorDiv(chunk.x, spacing);
        int cellZ = Math.floorDiv(chunk.z, spacing);
        for (int[] cell : EARLIER) {
            ChunkPos other = spread.getPotentialStructureChunk(seed, (cellX + cell[0]) * spacing,
                    (cellZ + cell[1]) * spacing);
            if (desert(biomes, sampler, other.getMiddleBlockX(), quartY, other.getMiddleBlockZ(), desert)) {
                return false;
            }
        }
        return true;
    }

    private static boolean desert(BiomeSource biomes, Climate.Sampler sampler, int x, int quartY, int z,
            Predicate<Holder<Biome>> desert) {
        return desert.test(biomes.getNoiseBiome(QuartPos.fromBlock(x), quartY, QuartPos.fromBlock(z), sampler));
    }

    @Override
    public StructureType<?> type() {
        return D4CAddon.DEVIL_PALM_STRUCTURE.get();
    }
}
