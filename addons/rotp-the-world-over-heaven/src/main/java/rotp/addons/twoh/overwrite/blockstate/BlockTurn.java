package rotp.addons.twoh.overwrite.blockstate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.undo.BlockHalves;

/**
 * What a word makes of the block in a cell, and of the rest of it in the next one: a door, a bed, a tall plant and two
 * chests in one are one thing.
 *
 * @param code  OK, or why it cannot be; then there are no cells
 * @param cells the cells that change, each with its new state; the block's own cell or the lower half first
 */
public record BlockTurn(Code code, Map<BlockPos, BlockState> cells) {
    /** The chunk of {@code pos} has to be loaded. */
    public static BlockTurn of(Level level, BlockPos pos, BlockFact fact, String word) {
        var state = level.getBlockState(pos);
        if (fact == BlockFact.RIPE && state.getBlock() instanceof PitcherCropBlock) {
            return pitcher(level, state.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos, word);
        }
        var next = fact.with(state, word);
        if (next == null) return refused(Code.WRONG_TARGET);
        var cells = new LinkedHashMap<BlockPos, BlockState>();
        cells.put(pos.immutable(), next);
        var rest = BlockHalves.rest(pos, state);
        if (rest != null) {
            if (!level.isLoaded(rest)) return refused(Code.TARGET_LOST);
            var other = level.getBlockState(rest);
            boolean isWhole = BlockHalves.oneThing(pos, state, rest, other);
            // another mod's halves can stand to each other in another way
            if (!isWhole && fact == BlockFact.FACING) return refused(Code.WRONG_TARGET);
            var otherNext = isWhole ? fact.with(other, word) : null;
            if (otherNext != null) cells.put(rest.immutable(), otherNext);
        }
        return changing(level, cells);
    }

    /** It grows its upper half and loses it again. */
    private static BlockTurn pitcher(Level level, BlockPos lower, String word) {
        var state = level.getBlockState(lower);
        var next = state.getBlock() instanceof PitcherCropBlock ? BlockFact.RIPE.with(state, word) : null;
        if (next == null) return refused(Code.WRONG_TARGET);
        var cells = new LinkedHashMap<BlockPos, BlockState>();
        cells.put(lower.immutable(), next);
        var above = level.getBlockState(lower.above());
        boolean isTall = above.is(state.getBlock()) && above.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.UPPER;
        if (next.getValue(PitcherCropBlock.AGE) >= BlockHalves.TALL_PITCHER_AGE) {
            if (!isTall && !above.isAir()) return refused(Code.POSITION_UNSAFE);
            cells.put(lower.above(), next.setValue(PitcherCropBlock.HALF, DoubleBlockHalf.UPPER));
        } else if (isTall) {
            cells.put(lower.above(), Blocks.AIR.defaultBlockState());
        }
        return changing(level, cells);
    }

    private static BlockTurn changing(Level level, Map<BlockPos, BlockState> cells) {
        cells.entrySet().removeIf(cell -> level.getBlockState(cell.getKey()) == cell.getValue());
        if (cells.isEmpty()) return refused(Code.ALREADY_EXISTS);
        for (var cell : cells.entrySet()) {
            var state = level.getBlockState(cell.getKey());
            // what hangs on a wall needs one on the other side too
            if (cell.getValue().is(state.getBlock()) && state.canSurvive(level, cell.getKey())
                    && !cell.getValue().canSurvive(level, cell.getKey())) return refused(Code.WRONG_TARGET);
        }
        return new BlockTurn(Code.OK, Collections.unmodifiableMap(cells));
    }

    public static BlockTurn refused(Code code) {
        return new BlockTurn(code, Map.of());
    }
}
