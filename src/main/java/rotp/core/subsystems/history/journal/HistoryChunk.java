package rotp.core.subsystems.history.journal;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Added to every LevelChunk by LevelChunkHistoryMixin. The chunk points to the journals that cover it and never the
 * other way, so nothing a session stores keeps a chunk or a level alive.
 */
public interface HistoryChunk {

	@Nullable
	Object jojo_ripples$historyBindings();

	int jojo_ripples$historyEpoch();

	void jojo_ripples$setHistoryBindings(Object bindings, int epoch);

	/** Between the chunk's load event and its unload event. */
	boolean jojo_ripples$historyLoaded();

	/**
	 * LevelChunk.setBlockState without the old block's removal callback and the new block's placement callback, and
	 * without journalling. Sections, heightmaps, light and the block entity slot are handled as vanilla handles them.
	 *
	 * @return the state replaced, or null if nothing changed
	 */
	@Nullable
	BlockState jojo_ripples$setBlockStateSilently(BlockPos pos, BlockState state);
}
