package rotp.addons.twoh.overwrite.undo;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.core.api.history.SilentBlocks;

/** Blocks as if somebody had put them there: whole, fitting their place, and alive although nothing reacted to their writing. */
public final class PlacedBlocks {
    private PlacedBlocks() {}

    /**
     * The ways a whole block can stand with its lower half or its foot in this cell, the best first. Whether there is room
     * for all parts of one is the caller's to ask.
     *
     * @param facing where a door or a bed points if it can
     */
    public static Stream<List<Part>> layouts(BlockPos pos, BlockState block, Direction facing) {
        if (block.getBlock() instanceof BedBlock) {
            return Stream.of(facing, facing.getClockWise(), facing.getCounterClockWise(), facing.getOpposite())
                    .map(way -> WholeBlock.parts(pos, block.setValue(BedBlock.FACING, way)));
        }
        return Stream.of(WholeBlock.parts(pos, isWhole(block) ? block : block.trySetValue(BlockStateProperties.HORIZONTAL_FACING, facing)));
    }

    /**
     * As above, for a block that takes the place of another one: where that stands in two cells the new one comes into both
     * of them if it can, the same way round, so an iron door comes into the frame of a wooden one.
     *
     * @param old what stands in this cell; it may be an upper half or a head
     */
    public static Stream<List<Part>> layouts(ServerLevel level, BlockPos pos, BlockState old, BlockState block, Direction facing) {
        var ways = layouts(pos, block, facing);
        var rest = BlockHalves.other(pos, old);
        if (rest == null || !level.isLoaded(rest) || isWhole(block)) return ways;
        var oldRest = level.getBlockState(rest);
        var here = new Part(pos, block.getBlock().withPropertiesOf(old));
        var there = new Part(rest, block.getBlock().withPropertiesOf(oldRest));
        if (!isRest(pos, old, rest, oldRest) || !isRest(pos, here.state(), rest, there.state())) return ways;
        return Stream.concat(Stream.of(rest.getY() < pos.getY() ? List.of(there, here) : List.of(here, there)), ways);
    }

    /** Whether one cell holds all of it. */
    private static boolean isWhole(BlockState block) {
        return WholeBlock.parts(BlockPos.ZERO, block).size() == 1;
    }

    /** Whether the block at {@code otherPos} is the other half of this one. */
    public static boolean isRest(BlockPos pos, BlockState state, BlockPos otherPos, BlockState other) {
        return BlockHalves.belong(pos, state, otherPos, other);
    }

    /** Leaves do not wither without a trunk, and water is in a block only where water was. */
    public static BlockState fitting(BlockState block, BlockState before) {
        return block.trySetValue(BlockStateProperties.PERSISTENT, true)
                .trySetValue(BlockStateProperties.WATERLOGGED, before.getFluidState().getType() == Fluids.WATER);
    }

    /**
     * After blocks were written without any reaction: they join what stands beside them, fluids flow, fire burns, sand falls,
     * and what stands around hears of them. What keeps a record of the cells has to have it by now, some change on the spot.
     *
     * @param before the written cells with what stood in them
     */
    public static void wake(ServerLevel level, Map<BlockPos, BlockState> before) {
        before.keySet().forEach(pos -> join(level, pos));
        before.forEach((pos, was) -> level.getBlockState(pos).onPlace(level, pos, was, false));
        Neighbours.tell(level, before);
    }

    /** A fence reaches for the fence beside it, a stair turns its corner. */
    private static void join(ServerLevel level, BlockPos pos) {
        var written = level.getBlockState(pos);
        var joined = written;
        for (var side : Direction.values()) {
            var beside = pos.relative(side);
            if (level.isLoaded(beside)) joined = joined.updateShape(side, level.getBlockState(beside), level, pos, beside);
        }
        if (joined != written && joined.is(written.getBlock())) SilentBlocks.set(level, pos, joined);
    }
}
