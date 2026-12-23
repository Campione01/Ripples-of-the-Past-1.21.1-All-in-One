package rotp.core.api.history;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * A session that journals the blocks of a square of chunks from a mark on. It keeps the first state of each block
 * that changes, whatever changes it, and can put those blocks back. Entities and players are the add-on's own
 * business.
 *
 * <p>An add-on either lets the session restore ({@link #prepareRestore}), or reads what changed
 * ({@link #changedCopies}) and puts back what its own rules allow with {@link WorldCopies#prepareBlocks}.</p>
 */
public interface RangedMarkSession extends HistorySession {

	ResourceKey<Level> dimension();

	ChunkPos center();

	int chunkRadius();

	boolean covers(BlockPos pos);

	/** The blocks that changed since the mark, each with the state it had then, in no particular order. A copy. */
	List<BlockRecord> changedBlocks();

	/**
	 * The saved data of the block entity that stood at a position at the mark; null if there was none, or the
	 * session does not sample block entities, or the position's chunk was not loaded then and has not loaded since.
	 */
	@Nullable
	CompoundTag blockEntityAtMark(BlockPos pos);

	/**
	 * The sampled block entities, in loaded chunks, whose saved data is not the mark's any more: a container filled or
	 * emptied, whoever did it. Empty for a session that does not sample block entities.
	 */
	List<BlockEntityRecord> changedBlockEntities(ServerLevel level);

	/**
	 * Every block, in loaded chunks and in others, that is not what it was at the mark or does not hold what it held then,
	 * as it was then with everything in it; each place once. In a chunk that is out of memory an item or a fluid has to
	 * have gone in or out: a clock in the block's data alone does not count there. Empty once the session is closed.
	 */
	List<BlockCopy> changedCopies(ServerLevel level);

	/**
	 * Whether the chunk of a position is out of memory, and as it left the block there held another number of an item
	 * or another amount of a fluid than at the mark. False in a chunk that is in memory, where
	 * {@link WorldCopies#takeBlock} tells, and for a session that does not sample block entities.
	 */
	boolean leftWithOtherContents(BlockPos pos);

	/** Stages putting every changed block, and every sampled block entity that differs, back to the mark. */
	BlockRestore prepareRestore(ServerLevel level);
}
