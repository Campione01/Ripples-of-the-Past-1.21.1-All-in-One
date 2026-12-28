package rotp.addons.rokakaka;

import java.util.Optional;
import java.util.function.Predicate;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;

final class RokakakaStructure extends Structure {
    static final MapCodec<RokakakaStructure> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
            settingsCodec(builder), Sites.Kind.CODEC.fieldOf("site").forGetter(value -> value.kind)
    ).apply(builder, RokakakaStructure::new));

    private final Sites.Kind kind;

    private RokakakaStructure(StructureSettings settings, Sites.Kind kind) {
        super(settings);
        this.kind = kind;
    }

    @Override
    public StructureType<?> type() {
        return Sites.STRUCTURE.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!OverworldGeneratorGuard.isOverworld(context.chunkGenerator())) {
            return Optional.empty();
        }
        StructureSet set = context.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(kind.set);
        if (set == null || !(set.placement() instanceof SitePlacement placement) || placement.kind != kind) {
            return Optional.empty();
        }
        return terrain(context, placement);
    }

    /** The same terrain and spacing checks are used by generation, locate and the seeded density sample. */
    Optional<GenerationStub> terrain(GenerationContext context, SitePlacement placement) {
        ChunkPos chunk = context.chunkPos();
        int y = QuartPos.fromBlock(context.chunkGenerator().getSeaLevel());
        if (!placement.enabled || !accepts(placement, context.seed(), chunk, biomes()::contains,
                (x, z) -> context.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), y, QuartPos.fromBlock(z),
                        context.randomState().sampler()))) {
            return Optional.empty();
        }
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        int ground = context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(), context.randomState());
        if (ground < context.heightAccessor().getMinBuildHeight() + SitePiece.depth(kind)
                || ground + SitePiece.HEIGHT >= context.heightAccessor().getMaxBuildHeight()) {
            return Optional.empty();
        }
        BlockPos center = new BlockPos(x, ground, z);
        return Optional.of(new GenerationStub(center, builder -> builder.addPiece(
                new SitePiece(kind, center, placement.extraFruitChance))));
    }

    @FunctionalInterface
    interface Samples {
        Holder<Biome> at(int x, int z);
    }

    static boolean accepts(SitePlacement placement, long seed, ChunkPos chunk,
            Predicate<Holder<Biome>> center, Samples samples) {
        if (!ground(placement, chunk, center, samples)) {
            return false;
        }
        if (placement.minimum <= 0) {
            return true;
        }
        // Two cells away already clears the minimum. Only the row above and the cell to the left can win,
        // and only a neighbour that could generate itself and stands closer than the minimum separation.
        int cellX = Math.floorDiv(chunk.x, placement.spacing());
        int cellZ = Math.floorDiv(chunk.z, placement.spacing());
        for (int row = -1; row <= 0; row++) {
            for (int column = -1; column <= (row == -1 ? 1 : -1); column++) {
                ChunkPos other = placement.candidate(seed, cellX + column, cellZ + row);
                if (Math.max(Math.abs(other.x - chunk.x), Math.abs(other.z - chunk.z)) < placement.minimum
                        && ground(placement, other, center, samples)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean ground(SitePlacement placement, ChunkPos chunk, Predicate<Holder<Biome>> center,
            Samples samples) {
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        if (!center.test(samples.at(x, z))) {
            return false;
        }
        int radius = placement.footprint;
        if (radius > 0) {
            for (int dx = -radius; dx <= radius; dx += 2 * radius) {
                for (int dz = -radius; dz <= radius; dz += 2 * radius) {
                    Holder<Biome> corner = samples.at(x + dx, z + dz);
                    if (placement.kind == Sites.Kind.WALL_EYES
                            ? corner.is(BiomeTags.IS_OCEAN) || corner.is(BiomeTags.IS_RIVER)
                            : !center.test(corner)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
