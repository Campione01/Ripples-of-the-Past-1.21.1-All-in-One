package rotp.core.api.history;

import java.util.List;

import rotp.core.api.rollback.AtomicRollbackJournal;

import net.minecraft.world.level.ChunkPos;

/**
 * A staged restore of a ranged mark session's blocks. Blocks are written without their removal and placement
 * callbacks: nothing drops, nothing reacts while the write runs; neighbours are told once it is done.
 */
public interface BlockRestore {

	/** False when a chunk the restore has to write is not loaded ({@link #unloaded()}), or the session is closed. */
	boolean ready();

	/** The chunks that hold journalled blocks and are not loaded. */
	List<ChunkPos> unloaded();

	int blocks();

	int blockEntities();

	/**
	 * After it applied: how many blocks or block entities could not be brought back in any way. The rest went back all the
	 * same. What such a block held lies in its place once {@link #commit} ran, and a session keeps its record of it.
	 */
	default int leftOut() {
		return 0;
	}

	/** The write and its inverse. Each runs at most once. */
	AtomicRollbackJournal.Entry asJournalEntry(String id);

	/** After the entry applied: empties the journal of what was written back and wakes the restored blocks. */
	void commit();
}
