package rotp.addons.sbrextras.camp;

import java.util.List;
import java.util.Optional;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

public final class CampStructure extends Structure {
    static final MapCodec<CampStructure> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            settingsCodec(instance),
            StructureTemplatePool.CODEC.fieldOf("start_pool").forGetter(camp -> camp.pool),
            StructurePoolElement.CODEC.optionalFieldOf("snow_element").forGetter(camp -> camp.snow),
            Codec.intRange(0, 8).fieldOf("radius").forGetter(camp -> camp.radius),
            Codec.intRange(0, 32).fieldOf("max_height_difference").forGetter(camp -> camp.maxDifference)
    ).apply(instance, CampStructure::new));

    private final Holder<StructureTemplatePool> pool;
    private final Optional<StructurePoolElement> snow;
    private final int radius;
    private final int maxDifference;

    private CampStructure(StructureSettings settings, Holder<StructureTemplatePool> pool,
                          Optional<StructurePoolElement> snow, int radius, int maxDifference) {
        super(settings);
        this.pool = pool;
        this.snow = snow;
        this.radius = radius;
        this.maxDifference = maxDifference;
    }

    @Override
    public StructureType<?> type() {
        return CampFeature.CAMP.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        // Stored starts place their saved pieces directly, without passing this acquisition gate.
        if (!FeatureState.get(ServerLifecycleHooks.getCurrentServer()).allowsNew(Feature.CAMP)) {
            return Optional.empty();
        }
        return JigsawPlacement.addPieces(context, pool, Optional.empty(), 1, context.chunkPos().getWorldPosition(),
                false, Optional.of(Heightmap.Types.WORLD_SURFACE_WG), 80, PoolAliasLookup.EMPTY,
                DimensionPadding.ZERO, LiquidSettings.APPLY_WATERLOGGING).flatMap(stub -> fit(context, stub));
    }

    private Optional<GenerationStub> fit(GenerationContext context, GenerationStub stub) {
        // Materialize once so the rotation and palette used for sampling survive into the saved start.
        var pieces = stub.getPiecesBuilder();
        var piece = (PoolElementStructurePiece) pieces.build().pieces().getFirst();
        var box = piece.getBoundingBox();
        if (!isFlatDryGround(box, (x, z, type) -> context.chunkGenerator()
                .getFirstFreeHeight(x, z, type, context.heightAccessor(), context.randomState()))) {
            return Optional.empty();
        }
        BlockPos center = box.getCenter().atY(stub.position().getY());
        if (snow.isPresent() && snowyPlains(context.biomeSource(), context.randomState(), center)) {
            pieces.clear();
            pieces.addPiece(new PoolElementStructurePiece(context.structureTemplateManager(), snow.get(),
                    piece.getPosition(), piece.getGroundLevelDelta(), piece.getRotation(), box,
                    LiquidSettings.APPLY_WATERLOGGING));
        }
        return Optional.of(new GenerationStub(center, Either.right(pieces)));
    }

    private static boolean snowyPlains(BiomeSource source, RandomState random, BlockPos surface) {
        return source.getNoiseBiome(QuartPos.fromBlock(surface.getX()), QuartPos.fromBlock(surface.getY()),
                QuartPos.fromBlock(surface.getZ()), random.sampler()).is(Biomes.SNOWY_PLAINS);
    }

    @Override
    public void afterPlace(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                           RandomSource random, BoundingBox clip, ChunkPos chunk, PiecesContainer pieces) {
        if (snow.isEmpty()) {
            return;
        }
        var piece = (PoolElementStructurePiece) pieces.pieces().getFirst();
        var box = piece.getBoundingBox();
        var pivot = box.getCenter().atY(box.minY());
        var server = level.getLevel();
        if (!snowyPlains(generator.getBiomeSource(), server.getChunkSource().randomState(), pivot.above())) {
            return;
        }

        // Camp pools share their template ID. Ignore the unsaved corners of the oval.
        var template = server.getStructureManager().getOrCreate(pool.unwrapKey().orElseThrow().location());
        var settings = new StructurePlaceSettings().setRotation(piece.getRotation()).setBoundingBox(clip);
        for (var soil : List.of(Blocks.GRASS_BLOCK, Blocks.PODZOL)) {
            for (var block : template.filterBlocks(piece.getPosition(), settings, soil)) {
                var pos = block.pos();
                int dx = Math.abs(pos.getX() - pivot.getX());
                int dz = Math.abs(pos.getZ() - pivot.getZ());
                if (pos.getY() != pivot.getY() || dx + dz < 9 || Math.max(dx, dz) < 6) {
                    continue;
                }
                var state = level.getBlockState(pos);
                boolean covered = level.getBlockState(pos.above()).is(Blocks.SNOW);
                if (state.is(soil) && state.getValue(SnowyDirtBlock.SNOWY) != covered) {
                    level.setBlock(pos, state.setValue(SnowyDirtBlock.SNOWY, covered),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    @FunctionalInterface
    public interface Heights {
        int get(int x, int z, Heightmap.Types type);
    }

    public boolean isFlatDryGround(BoundingBox footprint, Heights heights) {
        BlockPos center = footprint.getCenter();
        int step = Math.max(1, radius / 2);
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (int dx = -radius; dx <= radius; dx += step) {
            for (int dz = -radius; dz <= radius; dz += step) {
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                int surface = heights.get(x, z, Heightmap.Types.WORLD_SURFACE_WG);
                if (surface != heights.get(x, z, Heightmap.Types.OCEAN_FLOOR_WG)) {
                    return false;
                }
                low = Math.min(low, surface);
                high = Math.max(high, surface);
                if (high - low > maxDifference) {
                    return false;
                }
            }
        }
        return true;
    }
}
