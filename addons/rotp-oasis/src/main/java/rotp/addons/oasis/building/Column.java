package rotp.addons.oasis.building;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import rotp.core.subsystems.history.copy.Halves;

/**
 * One column of a building: what stood on the ground, how many rows of it the ground has taken, and since when. The rows that are
 * still in the world are known here only as they were last seen; what becomes of them goes by the world.
 */
final class Column {
    static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** From the ground up. The first {@link #depth} of them are in the ground and nowhere else. */
    final BlockState[] rows;
    /** One bit for each row in the ground: somebody had taken its block before it got there. */
    int lost;
    /** One bit for each row in the ground: its block was waiting for a tick of its own. */
    int waiting;
    /** Who has taken the block of a row since the column last moved, while the server runs; see {@link RewrittenColumns}. */
    final Map<Integer, UUID> takers = new HashMap<>();
    private final LongArrayList times = new LongArrayList();
    private final IntArrayList depths = new IntArrayList();

    Column(BlockState[] rows) {
        this.rows = rows;
    }

    int depth() {
        return depths.isEmpty() ? 0 : depths.getInt(depths.size() - 1);
    }

    /** How deep it was at the end of this game tick. */
    int depthAt(long time) {
        int then = 0;
        for (int i = 0; i < times.size() && times.getLong(i) <= time; i++) {
            then = depths.getInt(i);
        }
        return then;
    }

    /** By a step, by its rise or by a rewind. What was before stays known: the same moment can be asked for again. */
    void moved(long time, int depth) {
        times.add(time);
        depths.add(depth);
        takers.clear();
    }

    int changes() {
        return times.size();
    }

    long time(int change) {
        return times.getLong(change);
    }

    int depth(int change) {
        return depths.getInt(change);
    }

    boolean isLost(int row) {
        return (lost & 1 << row) != 0;
    }

    boolean waits(int row) {
        return (waiting & 1 << row) != 0;
    }

    static int with(int bits, int row, boolean on) {
        return on ? bits | 1 << row : bits & ~(1 << row);
    }

    /** Whether this block is, as it stands there now, the one of this row or what has become of it. */
    boolean holds(int row, BlockState now) {
        return row >= depth() && row < rows.length && !rows[row].isAir() && !now.isAir() && !now.hasBlockEntity();
    }

    /** Whether these are the two halves of one thing, a door, a tall plant or a piston with its head, one on the other. */
    static boolean areHalves(BlockState lower, BlockState upper) {
        BlockPos above = BlockPos.ZERO.above();
        return above.equals(Halves.otherPart(BlockPos.ZERO, lower)) && BlockPos.ZERO.equals(Halves.otherPart(above, upper))
                && (upper.is(lower.getBlock()) || lower.getBlock() instanceof PistonBaseBlock || upper.getBlock() instanceof PistonBaseBlock);
    }

    /** Whether the lowest cell is empty at this depth: the upper half of a door goes out of the world with the lower one. */
    boolean isHalfGone(int depth) {
        return depth > 0 && depth < rows.length && areHalves(rows[depth - 1], rows[depth]);
    }

    /** How many of the cells hold what they would hold if it were this deep. */
    int fits(BlockState[] cells, int depth) {
        int fitting = 0;
        for (int i = 0; i < cells.length; i++) {
            BlockState due = i + depth < rows.length && !(i == 0 && isHalfGone(depth)) ? rows[i + depth] : AIR;
            if (due.isAir() ? cells[i].isAir() : cells[i].is(due.getBlock())) {
                fitting++;
            }
        }
        return fitting;
    }

    /** The first of these depths that the cells fit best. */
    int likeliest(BlockState[] cells, int... depths) {
        int best = depths[0];
        for (int depth : depths) {
            if (fits(cells, depth) > fits(cells, best)) {
                best = depth;
            }
        }
        return best;
    }
}
