package rotp.core.subsystems.history.copy;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Blocks that stand in two places: one half does not come back without the other. */
public final class Halves {
	private Halves() {}

	/** The place of the other half, that of a double chest too; null for a block that stands alone. */
	@Nullable
	public static BlockPos other(BlockPos pos, BlockState state) {
		if (state.hasProperty(ChestBlock.TYPE) && state.hasProperty(ChestBlock.FACING)) {
			return state.getValue(ChestBlock.TYPE) != ChestType.SINGLE ? pos.relative(ChestBlock.getConnectedDirection(state)) : null;
		}
		return otherPart(pos, state);
	}

	/** The place of the part a bed, a door, a tall plant or a piston breaks without; null for any other block. */
	@Nullable
	public static BlockPos otherPart(BlockPos pos, BlockState state) {
		if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
			return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
		}
		if (state.getBlock() instanceof BedBlock) {
			return pos.relative(BedBlock.getConnectedDirection(state));
		}
		if (state.getBlock() instanceof PistonBaseBlock) {
			return state.getValue(PistonBaseBlock.EXTENDED) ? pos.relative(state.getValue(PistonBaseBlock.FACING)) : null;
		}
		return state.getBlock() instanceof PistonHeadBlock
				? pos.relative(state.getValue(PistonHeadBlock.FACING).getOpposite()) : null;
	}

	/** Whether this half is the one that carries the block's item. */
	public static boolean carriesItem(BlockState state) {
		return !(state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
				&& state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER)
				&& !(state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD);
	}
}
