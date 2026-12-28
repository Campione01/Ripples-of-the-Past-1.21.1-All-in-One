package rotp.core.subsystems.history.area;

import rotp.core.subsystems.history.copy.Halves;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.PistonType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/** The two cells of a block that breaks without its other part, see {@link Halves#otherPart}. */
final class AreaHalves {
	private AreaHalves() {}

	static boolean isPart(BlockState state) {
		return Halves.otherPart(BlockPos.ZERO, state) != null;
	}

	/** Whether these two are the two parts of one block. */
	static boolean belong(BlockPos pos, BlockState state, BlockPos otherPos, BlockState other) {
		return otherPos.equals(Halves.otherPart(pos, state)) && pos.equals(Halves.otherPart(otherPos, other))
				&& (state.is(other.getBlock()) || state.getBlock() instanceof PistonBaseBlock
						|| other.getBlock() instanceof PistonBaseBlock);
	}

	/** The part that belongs beside this one, standing in this fluid. */
	static BlockState counterpart(BlockState part, FluidState fluid) {
		BlockState other;
		if (part.getBlock() instanceof BedBlock) {
			other = part.setValue(BedBlock.PART, part.getValue(BedBlock.PART) == BedPart.HEAD ? BedPart.FOOT : BedPart.HEAD);
		}
		else if (part.getBlock() instanceof PistonBaseBlock) {
			other = Blocks.PISTON_HEAD.defaultBlockState()
					.setValue(PistonHeadBlock.FACING, part.getValue(PistonBaseBlock.FACING))
					.setValue(PistonHeadBlock.TYPE, part.is(Blocks.STICKY_PISTON) ? PistonType.STICKY : PistonType.DEFAULT);
		}
		else if (part.getBlock() instanceof PistonHeadBlock) {
			other = (part.getValue(PistonHeadBlock.TYPE) == PistonType.STICKY ? Blocks.STICKY_PISTON : Blocks.PISTON)
					.defaultBlockState().setValue(PistonBaseBlock.FACING, part.getValue(PistonHeadBlock.FACING))
					.setValue(PistonBaseBlock.EXTENDED, true);
		}
		else {
			other = part.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
					part.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
							? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER);
		}
		return other.trySetValue(BlockStateProperties.WATERLOGGED, fluid.isSourceOfType(Fluids.WATER));
	}

	/** What is left of a cell when the block in it goes: the water it stood in, or nothing. */
	static BlockState without(BlockState state) {
		return state.getFluidState().createLegacyBlock();
	}
}
