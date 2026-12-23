package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.HistorySession;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.session.RangedMarkSessionImpl;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * A ranged mark session's blocks and sampled block entities put back in one step, with its inverse.
 */
public final class RangedBlockRestore implements BlockRestore {
	private final RangedMarkSessionImpl session;
	private final ServerLevel level;
	private final BlockReturn returning;
	private final List<BlockReturn.Share> work = new ArrayList<>();
	private final List<ChunkPos> unloaded = new ArrayList<>();
	private final List<BlockWork.Undo> blockUndo = new ArrayList<>();
	private final List<BlockWork.BlockEntityUndo> blockEntityUndo = new ArrayList<>();
	private final List<BlockPos> restored = new ArrayList<>();
	private final int[] blockEntityCounts = new int[2];
	private int stagedBlocks;
	private int blocks;
	private boolean started;
	private boolean applied;
	private boolean committed;

	public RangedBlockRestore(RangedMarkSessionImpl session, ServerLevel level) {
		this.session = session;
		this.level = level;
		this.returning = new BlockReturn(level, false);
		if (session.state() != HistorySession.State.OPEN || !level.dimension().equals(session.dimension())) {
			return;
		}
		LongOpenHashSet planned = new LongOpenHashSet();
		Long2ObjectOpenHashMap<ChunkPage> pages = session.pages().get(session.dimension());
		if (pages != null) {
			for (Long2ObjectMap.Entry<ChunkPage> entry : pages.long2ObjectEntrySet()) {
				if (entry.getValue().isEmpty()) {
					continue;
				}
				LevelChunk chunk = LoadedChunks.find(level, entry.getLongKey());
				if (chunk == null) {
					unloaded.add(new ChunkPos(entry.getLongKey()));
				}
				else {
					planned.add(entry.getLongKey());
					work.add(returning.add(chunk, entry.getValue(), session.chunkImages().get(entry.getLongKey())));
					stagedBlocks += entry.getValue().size();
				}
			}
		}
		// a container emptied without a block change differs only in its block entity
		for (Long2ObjectMap.Entry<ChunkImage> entry : session.chunkImages().long2ObjectEntrySet()) {
			if (!planned.contains(entry.getLongKey())) {
				LevelChunk chunk = LoadedChunks.find(level, entry.getLongKey());
				if (chunk != null) {
					work.add(returning.add(chunk, null, entry.getValue()));
				}
			}
		}
	}

	@Override
	public boolean ready() {
		return session.state() == HistorySession.State.OPEN && level.dimension().equals(session.dimension())
				&& unloaded.isEmpty();
	}

	@Override
	public List<ChunkPos> unloaded() {
		return List.copyOf(unloaded);
	}

	@Override
	public int blocks() {
		return applied ? blocks : stagedBlocks;
	}

	@Override
	public int blockEntities() {
		return blockEntityCounts[0];
	}

	@Override
	public int leftOut() {
		return blockEntityCounts[1];
	}

	@Override
	public AtomicRollbackJournal.Entry asJournalEntry(String id) {
		return AtomicRollbackJournal.entry(id, this::apply, this::undo);
	}

	private void apply() {
		if (!ready()) {
			throw new IllegalStateException("The block restore of session " + session.id() + " is not ready");
		}
		if (started) {
			throw new IllegalStateException("A block restore applies once");
		}
		started = true;
		returning.prepare();
		blocks = returning.writeBlocks(session, blockUndo, restored);
		returning.writeContents(blockEntityUndo, blockEntityCounts);
		applied = true;
	}

	private void undo() {
		if (committed) {
			return;
		}
		Recovery recovery = new Recovery();
		recovery.attempt(() -> BlockWork.undoBlockEntities(blockEntityUndo));
		recovery.attempt(() -> BlockWork.undo(blockUndo, session));
		restored.clear();
		blocks = 0;
		blockEntityCounts[0] = 0;
		blockEntityCounts[1] = 0;
		applied = false;
		recovery.throwIfFailed();
	}

	@Override
	public void commit() {
		if (!applied || committed) {
			return;
		}
		committed = true;
		blockUndo.clear();
		blockEntityUndo.clear();
		if (session.state() == HistorySession.State.OPEN) {
			for (BlockReturn.Share share : work) {
				ChunkPage returned = share.returned();
				if (returned != null) {
					session.settlePage(session.dimension(), share.chunk().getPos().toLong(), returned);
				}
			}
			BlockJournal.changed();
		}
		BlockWork.wake(level, restored);
		restored.clear();
		returning.finish();
	}
}
