package rotp.core.api.history;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * A session that journals the blocks of a square of chunks from a mark on. It keeps the first state of each block
 * that changes, whatever changes it, and can put those blocks back. Entities and players are the add-on's own
 * business.
 */
public interface RangedMarkSession extends HistorySession {

	ResourceKey<Level> dimension();

	ChunkPos center();

	int chunkRadius();

	boolean covers(BlockPos pos);

	/** The blocks that differ from the mark, in no particular order. A copy. */
	List<BlockRecord> changedBlocks();

	/** Stages putting every changed block, and every sampled block entity that differs, back to the mark. */
	BlockRestore prepareRestore(ServerLevel level);
}
