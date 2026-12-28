package rotp.addons.anubis.world;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * The sand around the building: a high dune in the west and one behind, a hollow in the east where the shaft of the broken column
 * lies. Near the walls the desert is drawn to the building's own level and runs out into what was there before. Always before the
 * building, which then cuts its own room out of it.
 */
final class RuinDunes extends StructurePiece {
    /** Beyond this the ground stays as it is. */
    private static final double JOINS_ON_WITHIN_BLOCKS = 10;
    private static final BlockPos FROM = new BlockPos(-22, -4, -10);
    private static final BlockPos TO = new BlockPos(21, 12, 30);
    private static final long RIPPLES_SEED = 500;
    private static final BlockState SHAFT = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
    private static final BlockState SHAFT_END = Blocks.CUT_SANDSTONE_SLAB.defaultBlockState();
    /** What lies or grows on the sand, by column: the shaft of the broken column and a few dry bushes. */
    private static final Map<Column, BlockState> ON_THE_SAND = Map.of(
            new Column(12, 5), SHAFT, new Column(12, 6), SHAFT, new Column(13, 5), SHAFT, new Column(13, 6), SHAFT,
            new Column(14, 5), SHAFT_END, new Column(14, 6), SHAFT_END,
            new Column(16, 0), Blocks.DEAD_BUSH.defaultBlockState(), new Column(12, 10), Blocks.DEAD_BUSH.defaultBlockState(),
            new Column(10, -7), Blocks.DEAD_BUSH.defaultBlockState());

    private record Column(int x, int z) {}

    private final RuinSite site;

    RuinDunes(RuinSite site) {
        super(WorldSetup.RUIN_DUNES.get(), 0, BoundingBox.fromCorners(site.toWorld(FROM), site.toWorld(TO)));
        this.site = site;
    }

    RuinDunes(CompoundTag tag) {
        super(WorldSetup.RUIN_DUNES.get(), tag);
        site = new RuinSite(new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z")), RuinPiece.turnOf(tag));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("x", site.origin().getX());
        tag.putInt("y", site.origin().getY());
        tag.putInt("z", site.origin().getZ());
        RuinPiece.writeTurn(tag, site.turn());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
            BoundingBox box, ChunkPos chunk, BlockPos pivot) {
        SimplexNoise ripples = new SimplexNoise(RandomSource.create(RIPPLES_SEED));
        for (int x = Math.max(box.minX(), boundingBox.minX()); x <= Math.min(box.maxX(), boundingBox.maxX()); x++) {
            for (int z = Math.max(box.minZ(), boundingBox.minZ()); z <= Math.min(box.maxZ(), boundingBox.maxZ()); z++) {
                BlockPos column = site.toRuin(new BlockPos(x, site.origin().getY(), z));
                if (!isInBuilding(column.getX(), column.getZ())) {
                    shape(level, x, z, column, ripples);
                }
            }
        }
    }

    private static boolean isInBuilding(int x, int z) {
        return x >= 0 && x < RuinSite.WIDTH_BLOCKS && z >= 0 && z < RuinSite.LENGTH_BLOCKS;
    }

    private void shape(WorldGenLevel level, int x, int z, BlockPos column, SimplexNoise ripples) {
        int floor = site.origin().getY();
        int firstFree = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, firstFree - 1, z);
        BlockState top = level.getBlockState(at);
        if (!top.getFluidState().isEmpty()) {
            return;
        }
        BlockState sand = (top.is(Blocks.RED_SAND) ? Blocks.RED_SAND : Blocks.SAND).defaultBlockState();
        int wanted = floor + sandHeight(column.getX(), column.getZ(), firstFree - floor, ripples);
        for (int y = firstFree; y < wanted; y++) {
            level.setBlock(at.setY(y), sand, 2);
        }
        for (int y = firstFree - 1; y >= wanted; y--) {
            level.setBlock(at.setY(y), Blocks.AIR.defaultBlockState(), 2);
        }
        if (wanted < firstFree) {
            level.setBlock(at.setY(wanted - 1), sand, 2);
        }
        BlockState onIt = ON_THE_SAND.get(new Column(column.getX(), column.getZ()));
        if (onIt != null && onIt.canSurvive(level, at.setY(wanted))) {
            level.setBlock(at, onIt, 2);
        }
    }

    /**
     * How many blocks of sand stand in this column, counted from the floor of the chamber.
     *
     * @param x and z a column of the ruin outside of the building
     * @param before how high the ground was, counted alike
     */
    static int sandHeight(int x, int z, int before, SimplexNoise ripples) {
        double away = Math.hypot(Math.max(0, Math.max(-x, x - RuinSite.WIDTH_BLOCKS + 1)),
                Math.max(0, Math.max(-z, z - RuinSite.LENGTH_BLOCKS + 1)));
        double ofTheDesert = Mth.smoothstep(Mth.clamp(away / JOINS_ON_WITHIN_BLOCKS, 0, 1));
        double height = Mth.lerp(ofTheDesert, RuinSite.SURFACE_Y, before);
        height += 5.4 * hill((x + 8) / 8.5, (z - 11) / 11.0);
        height += 3.2 * hill((x - 3) / 10.0, (z - 21) / 6.0);
        height -= 1.3 * hill(Math.max(Math.abs(x - 15) - 3.5, 0) / 3, Math.max(Math.abs(z - 4) - 7, 0) / 3.5);
        height += 0.45 * (1 - ofTheDesert) * ripples.getValue(x / 8.0, z / 8.0);
        return (int) Math.round(height);
    }

    private static double hill(double x, double z) {
        return Math.exp(-x * x - z * z);
    }
}
