package rotp.core.subsystems.history.area;

import java.util.function.Predicate;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where written cells meet others. Both sides are asked by the game's own rules whether they can stand like this (a
 * torch whose wall is gone falls, fences join, water flows) and hear of each other as after any change of a block.
 * Between two cells of the same state nothing is asked: that state could stand once and goes on by its own ticks. A
 * comparator outside also hears of a container inside that stayed and holds something else.
 */
final class AreaEdge {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Vanilla's limit for one chain of shape updates. */
	private static final int CHAIN_LIMIT = 512;
	private static final Direction[] DIRECTIONS = Direction.values();

	private final ServerLevel level;
	private int failures;

	private AreaEdge(ServerLevel level) {
		this.level = level;
	}

	/** @param settled whether an unwritten cell holds the same state of the place as the written ones */
	static void settle(ServerLevel level, AreaDelta delta, Predicate<BlockPos> settled) {
		new AreaEdge(level).settleAll(delta, settled);
	}

	private void settleAll(AreaDelta delta, Predicate<BlockPos> settled) {
		CellSet written = new CellSet(delta, level.getMinBuildHeight());
		for (ChunkDelta part : delta.cells()) {
			int minX = part.chunk.getMinBlockX();
			int minZ = part.chunk.getMinBlockZ();
			for (int index = 0; index < part.size(); index++) {
				int cell = part.cell(index);
				int x = minX + (cell & 15);
				int y = (cell >> 8) + part.minBuildHeight;
				int z = minZ + (cell >> 4 & 15);
				for (Direction direction : DIRECTIONS) {
					int besideX = x + direction.getStepX();
					int besideY = y + direction.getStepY();
					int besideZ = z + direction.getStepZ();
					if (written.contains(besideX, besideY, besideZ) || level.isOutsideBuildHeight(besideY)) {
						continue;
					}
					BlockPos beside = new BlockPos(besideX, besideY, besideZ);
					if (!settled.test(beside) && isLoaded(beside)) {
						settle(new BlockPos(x, y, z), direction, beside);
					}
				}
			}
		}
		for (long packed : delta.dataAfter().keySet()) {
			BlockPos pos = BlockPos.of(packed);
			if (!written.contains(pos.getX(), pos.getY(), pos.getZ()) && isReadFromOutside(pos, settled)) {
				tellComparators(pos);
			}
		}
		if (failures > 1) {
			LOGGER.error("Area write: {} more blocks at the edge failed", failures - 1);
		}
	}

	/** A comparator reads a container beside it, or one behind the block beside it. */
	private static boolean isReadFromOutside(BlockPos pos, Predicate<BlockPos> settled) {
		return Direction.Plane.HORIZONTAL.stream().anyMatch(direction ->
				!settled.test(pos.relative(direction)) || !settled.test(pos.relative(direction, 2)));
	}

	private void tellComparators(BlockPos pos) {
		try {
			level.updateNeighbourForOutputSignal(pos, level.getBlockState(pos).getBlock());
		}
		catch (RuntimeException exception) {
			if (failures++ == 0) {
				LOGGER.error("Area write: the blocks around the container at {} could not be told what it holds", pos, exception);
			}
		}
	}

	private void settle(BlockPos pos, Direction direction, BlockPos beside) {
		try {
			level.neighborShapeChanged(direction.getOpposite(), level.getBlockState(pos), beside, pos, Block.UPDATE_ALL,
					CHAIN_LIMIT);
			level.neighborShapeChanged(direction, level.getBlockState(beside), pos, beside, Block.UPDATE_ALL, CHAIN_LIMIT);
			BlockState state = level.getBlockState(pos);
			BlockState other = level.getBlockState(beside);
			level.neighborChanged(beside, state.getBlock(), pos);
			level.neighborChanged(pos, other.getBlock(), beside);
		}
		catch (RuntimeException exception) {
			if (failures++ == 0) {
				LOGGER.error("Area write: the blocks at {} and {} could not settle beside each other", pos, beside, exception);
			}
		}
	}

	private boolean isLoaded(BlockPos pos) {
		return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
				SectionPos.blockToSectionCoord(pos.getZ())) != null;
	}
}
