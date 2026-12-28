package rotp.addons.twoh.overwrite.undo;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import rotp.core.api.history.SilentBlocks;

/**
 * Tells what stands around blocks whose state was written, as any change would: wire carries on, a fence joins, a torch
 * without hold falls. The blocks themselves hear nothing. A lamp that was written as lit would look for a signal and go out.
 */
final class Neighbours {
    private Neighbours() {}

    /** After all of them have changed. {@code before}: the cells that did, with what was there. */
    static void tell(ServerLevel level, Map<BlockPos, BlockState> before) {
        before.keySet().forEach(pos -> fit(level, pos));
        before.forEach((pos, was) -> {
            var now = level.getBlockState(pos);
            var fluid = now.getFluidState();
            if (!fluid.isEmpty()) level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            boolean signals = was.isSignalSource() || now.isSignalSource();
            for (var side : Direction.values()) {
                var beside = pos.relative(side);
                var back = side.getOpposite();
                if (before.containsKey(beside) || !level.isLoaded(beside)) continue;
                level.neighborShapeChanged(back, now, beside, pos, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT);
                // Without a signal there is nothing in it for a block that was written itself, unless it lost its hold.
                if (signals || !CoveredCells.holdsState(level, beside) || !level.getBlockState(beside).canSurvive(level, beside)) {
                    level.neighborChanged(beside, now.getBlock(), pos);
                }
                if (was.getDirectSignal(level, pos, back) != now.getDirectSignal(level, pos, back)) {
                    level.updateNeighborsAtExceptFromFacing(beside, now.getBlock(), back);
                }
            }
            if (was.hasAnalogOutputSignal() || now.hasAnalogOutputSignal()) {
                level.updateNeighbourForOutputSignal(pos, now.getBlock());
            }
        });
    }

    /** The corner of a stair and the posts of a gate go by the blocks beside them. */
    private static void fit(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof StairBlock) && !(state.getBlock() instanceof FenceGateBlock)) return;
        var side = state.getValue(HorizontalDirectionalBlock.FACING).getClockWise();
        var beside = pos.relative(side);
        if (!level.isLoaded(beside)) return;
        var fitting = state.updateShape(side, level.getBlockState(beside), level, pos, beside);
        if (fitting.is(state.getBlock())) SilentBlocks.set(level, pos, fitting);
    }
}
