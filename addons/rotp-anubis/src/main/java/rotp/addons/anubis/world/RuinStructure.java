package rotp.addons.anubis.world;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;

/**
 * The small half buried ruin in the desert. The world makes the building and the sand around it, never the sword: that one is set
 * down by {@link RuinKeeper} when somebody comes.
 */
public final class RuinStructure extends Structure {
    static final MapCodec<RuinStructure> CODEC = simpleCodec(RuinStructure::new);
    /** From so far away a chunk says that there is a ruin. */
    static final int KNOWN_WITHIN_BLOCKS = 32;
    private static final int UNEVEN_AT_MOST_BLOCKS = 4;
    private static final int LOOK_AHEAD_BLOCKS = 10;
    private static final int LOOK_AT_CORNERS_BLOCKS = 8;

    RuinStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    public StructureType<?> type() {
        return WorldSetup.RUIN.get();
    }

    // -- Where one can stand ----------------------------------------------------------------------------------------------

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!RuinConfig.spawns()) {
            return Optional.empty();
        }
        ChunkPos chunk = context.chunkPos();
        // High above, where no cave has a biome of its own. The biome costs least, and most places end here.
        BlockPos middle = chunk.getMiddleBlockPosition(context.heightAccessor().getMaxBuildHeight() - 1);
        if (!context.validBiome().test(context.biomeSource().getNoiseBiome(QuartPos.fromBlock(middle.getX()),
                QuartPos.fromBlock(middle.getY()), QuartPos.fromBlock(middle.getZ()), context.randomState().sampler()))) {
            return Optional.empty();
        }
        RuinSite site = fit(context, middle);
        return site == null ? Optional.empty() : Optional.of(new GenerationStub(site.toWorld(5, RuinSite.SURFACE_Y, 7), pieces -> {
            pieces.addPiece(new RuinDunes(site));
            pieces.addPiece(new RuinPiece(context.structureTemplateManager(), site));
        }));
    }

    /** Even, dry ground; the entrance looks to the lower side, so that the desert leans against the back. Null where there is none. */
    @Nullable
    private static RuinSite fit(GenerationContext context, BlockPos middle) {
        int[][] heights = new int[3][3];
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        int sum = 0;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                int far = x == 0 || z == 0 ? LOOK_AHEAD_BLOCKS : LOOK_AT_CORNERS_BLOCKS;
                int height = height(context, middle.getX() + x * far, middle.getZ() + z * far);
                heights[x + 1][z + 1] = height;
                lowest = Math.min(lowest, height);
                highest = Math.max(highest, height);
                sum += height;
            }
        }
        // At sea level or below it the first free height is water, or a beach the sea would run into.
        if (lowest <= context.chunkGenerator().getSeaLevel() || highest - lowest > UNEVEN_AT_MOST_BLOCKS) {
            return null;
        }
        Rotation best = Rotation.NONE;
        int bestFall = Integer.MIN_VALUE;
        for (Rotation turn : Rotation.getShuffled(context.random())) {
            Direction ahead = turn.rotate(Direction.NORTH);
            int fall = heights[1 - ahead.getStepX()][1 - ahead.getStepZ()] - heights[1 + ahead.getStepX()][1 + ahead.getStepZ()];
            if (fall > bestFall) {
                bestFall = fall;
                best = turn;
            }
        }
        return RuinSite.around(middle.atY(Math.round(sum / 9F)), best);
    }

    private static int height(GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(),
                context.randomState());
    }

    // -- Finding it again -------------------------------------------------------------------------------------------------

    /** Every chunk this box touches knows the ruin: whoever stands within that distance is told by the chunk they stand in. */
    @Override
    public BoundingBox adjustBoundingBox(BoundingBox box) {
        return box.inflatedBy(KNOWN_WITHIN_BLOCKS);
    }

    /**
     * One made by a command is a ruin like every other. The game itself tells the chunks nothing of it, and it would let the loose
     * sand fall at once that hangs at the hole in the roof until somebody stirs it.
     */
    @Override
    public void afterPlace(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
            BoundingBox box, ChunkPos chunk, PiecesContainer pieces) {
        RuinPiece building = level instanceof ServerLevel ? buildingOf(pieces.pieces()) : null;
        if (building == null) {
            return;
        }
        ChunkPos home = new ChunkPos(building.site().toWorld(RuinSite.REST));
        ChunkAccess here = level.getChunk(chunk.x, chunk.z);
        here.addReferenceForStructure(this, home.toLong());
        if (chunk.equals(home)) {
            here.setStartForStructure(this, new StructureStart(this, home, 0, pieces));
            ((ServerLevel) level).getBlockTicks().clearArea(building.getBoundingBox());
        }
    }

    /** Null for a start whose building could not be read. */
    @Nullable
    static RuinSite siteOf(StructureStart start) {
        RuinPiece building = buildingOf(start.getPieces());
        return building == null ? null : building.site();
    }

    @Nullable
    private static RuinPiece buildingOf(List<StructurePiece> pieces) {
        for (StructurePiece piece : pieces) {
            if (piece instanceof RuinPiece building) {
                return building;
            }
        }
        return null;
    }
}
