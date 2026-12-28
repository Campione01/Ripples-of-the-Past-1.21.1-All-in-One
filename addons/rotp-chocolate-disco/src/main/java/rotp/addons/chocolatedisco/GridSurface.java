package rotp.addons.chocolatedisco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Follow each file of the board outward, including steps and slabs, from the wearer's feet. */
final class GridSurface {
    private GridSurface() {}

    static BlockPos ground(Level level, BlockPos feet) {
        BlockPos.MutableBlockPos cursor = feet.mutable();
        for (int i = 0; i < 64; ++i) {
            if (!free(level, cursor)) return cursor.immutable();
            cursor.move(Direction.DOWN);
        }
        return feet;
    }

    static double[] scan(DiscoGrid grid) {
        int width = grid.width();
        double[] heights = new double[grid.cells()];
        for (int column = 0; column < width; column++) {
            int y = grid.origin().getY();
            for (int cell = column; cell < heights.length; cell += width) {
                BlockPos pos = grid.cellPos(cell).atY(y);
                heights[cell] = surface(grid.level, pos);
                y = (int) Math.ceil(heights[cell]) - 1;
            }
        }
        return heights;
    }

    private static double surface(Level level, BlockPos pos) {
        int y = pos.getY();
        if (!level.hasChunkAt(pos)) return y + 1;
        BlockPos.MutableBlockPos cursor = pos.mutable();
        if (free(level, cursor)) {
            for (int step = 0; step < 64; step++) {
                cursor.move(Direction.DOWN);
                if (!free(level, cursor)) return top(level, cursor);
            }
        }
        else {
            for (int step = 0; step < 10; step++) {
                cursor.move(Direction.UP);
                if (free(level, cursor)) return top(level, cursor.below());
            }
        }
        return y + 1;
    }

    private static boolean free(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static double top(Level level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return pos.getY() + shape.max(Direction.Axis.Y);
    }
}
