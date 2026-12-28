package rotp.addons.twoh.overwrite.undo;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import rotp.core.api.history.SilentBlocks;

/** Blocks that stand in two cells (beds, doors, tall plants, a piston and its head), and chests that join into one. */
public final class BlockHalves {
    /** From this age on a pitcher crop has an upper half. */
    public static final int TALL_PITCHER_AGE = 3;

    private BlockHalves() {}

    /** Where the rest of what this block is a part of belongs: its other half, or the chest it is one with. Null for a whole block. */
    public static @Nullable BlockPos rest(BlockPos pos, BlockState state) {
        var beside = joined(pos, state);
        return beside != null ? beside : other(pos, state);
    }

    /** Whether the block in {@link #rest} is that rest. */
    public static boolean oneThing(BlockPos pos, BlockState state, BlockPos restPos, BlockState rest) {
        return belong(pos, state, restPos, rest) || restPos.equals(joined(pos, state)) && sameChest(state, rest)
                && rest.getValue(ChestBlock.TYPE) == state.getValue(ChestBlock.TYPE).getOpposite();
    }

    /** The cell of the other half, or null for a block that stands alone. A half without the other breaks and drops. */
    static @Nullable BlockPos other(BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.BED_PART) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return pos.relative(BedBlock.getConnectedDirection(state));
        }
        if (state.getBlock() instanceof PitcherCropBlock && state.getValue(PitcherCropBlock.AGE) < TALL_PITCHER_AGE) return null;
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        }
        if (state.getBlock() instanceof PistonBaseBlock) {
            return state.getValue(PistonBaseBlock.EXTENDED) ? pos.relative(state.getValue(PistonBaseBlock.FACING)) : null;
        }
        return state.getBlock() instanceof PistonHeadBlock
                ? pos.relative(state.getValue(PistonHeadBlock.FACING).getOpposite()) : null;
    }

    static boolean belong(BlockPos pos, BlockState state, BlockPos otherPos, BlockState other) {
        return otherPos.equals(other(pos, state)) && pos.equals(other(otherPos, other))
                && (state.is(other.getBlock()) || state.getBlock() instanceof PistonBaseBlock
                        || other.getBlock() instanceof PistonBaseBlock);
    }

    /** After half a double chest is gone: the half that stays becomes a chest of its own. */
    static void part(ServerLevel level, BlockPos pos, BlockState gone) {
        var beside = joined(pos, gone);
        if (beside == null) return;
        var other = level.getBlockState(beside);
        if (sameChest(gone, other) && other.getValue(ChestBlock.TYPE) == gone.getValue(ChestBlock.TYPE).getOpposite()) {
            SilentBlocks.set(level, beside, other.setValue(ChestBlock.TYPE, ChestType.SINGLE));
        }
    }

    /** Half a double chest as it can stand here: joined to the chest beside it if that one is its other half or alone. */
    static BlockState fitting(ServerLevel level, BlockPos pos, BlockState half) {
        var beside = joined(pos, half);
        if (beside == null) return half;
        var other = level.getBlockState(beside);
        boolean joins = sameChest(half, other) && (other.getValue(ChestBlock.TYPE) == ChestType.SINGLE
                || other.getValue(ChestBlock.TYPE) == half.getValue(ChestBlock.TYPE).getOpposite());
        return joins ? half : half.setValue(ChestBlock.TYPE, ChestType.SINGLE);
    }

    /** After {@link #fitting}: the chest beside it joins too. */
    static void join(ServerLevel level, BlockPos pos, BlockState half) {
        var beside = joined(pos, half);
        if (beside != null) {
            SilentBlocks.set(level, beside, level.getBlockState(beside)
                    .setValue(ChestBlock.TYPE, half.getValue(ChestBlock.TYPE).getOpposite()));
        }
    }

    private static @Nullable BlockPos joined(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                ? pos.relative(ChestBlock.getConnectedDirection(state)) : null;
    }

    private static boolean sameChest(BlockState one, BlockState other) {
        return other.is(one.getBlock()) && other.getValue(ChestBlock.FACING) == one.getValue(ChestBlock.FACING);
    }
}
