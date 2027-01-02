package rotp.core.api.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;

/**
 * Whether land can be looked at at once. Level.isLoaded, hasChunkAt and hasChunk go by the chunk's ticket alone on the server:
 * they say yes to a chunk that is still being generated, and getBlockState or getChunk then stops the server until it is made.
 * Ask here before whatever happens each tick or looks where nobody has been.
 * <p>
 * On the server these answer false off its own thread. On the client the chunk is there or it is not, as with isLoaded.
 */
public final class FinishedChunks {
	private FinishedChunks() {}

	/** The chunk this block lies in, whatever its height. */
	public static boolean isReady(Level level, BlockPos pos) {
		return isReady(level, SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
	}

	/** By chunk coordinates, not blocks. */
	public static boolean isReady(Level level, int chunkX, int chunkZ) {
		return level.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
	}

	/** Every chunk of the area between two blocks, both in it, in either order. */
	public static boolean areReady(Level level, BlockPos from, BlockPos to) {
		int maxX = SectionPos.blockToSectionCoord(Math.max(from.getX(), to.getX()));
		int maxZ = SectionPos.blockToSectionCoord(Math.max(from.getZ(), to.getZ()));
		for (int x = SectionPos.blockToSectionCoord(Math.min(from.getX(), to.getX())); x <= maxX; x++) {
			for (int z = SectionPos.blockToSectionCoord(Math.min(from.getZ(), to.getZ())); z <= maxZ; z++) {
				if (!isReady(level, x, z)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * {@link #areReady} for a collision question about the area: BlockCollisions looks one block past a box on every side. A
	 * chunk that only that block round the area touches has to be finished or to have no ticket: one with a ticket is waited
	 * for, one without is passed over at once.
	 */
	public static boolean areReadyForCollision(Level level, BlockPos from, BlockPos to) {
		if (!areReady(level, from, to)) {
			return false;
		}
		int maxX = SectionPos.blockToSectionCoord(Math.max(from.getX(), to.getX()) + 1);
		int maxZ = SectionPos.blockToSectionCoord(Math.max(from.getZ(), to.getZ()) + 1);
		for (int x = SectionPos.blockToSectionCoord(Math.min(from.getX(), to.getX()) - 1); x <= maxX; x++) {
			for (int z = SectionPos.blockToSectionCoord(Math.min(from.getZ(), to.getZ()) - 1); z <= maxZ; z++) {
				if (!isReady(level, x, z) && level.getChunkSource().hasChunk(x, z)) {
					return false;
				}
			}
		}
		return true;
	}

	/** This block and those beside it: setting a block asks its neighbours, which may lie in the next chunk. */
	public static boolean isReadyWithNeighbours(Level level, BlockPos pos) {
		return areReady(level, pos.offset(-1, 0, -1), pos.offset(1, 0, 1));
	}
}
