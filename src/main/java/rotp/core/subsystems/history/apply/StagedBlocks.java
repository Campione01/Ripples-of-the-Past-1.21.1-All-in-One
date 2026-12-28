package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.history.BlockRestore;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.journal.BlockJournal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Blocks and block entities put back in one step, with its inverse. */
abstract class StagedBlocks implements BlockRestore {
	protected final ServerLevel level;
	protected final BlockReturn returning;
	protected final List<ChunkPos> unloaded = new ArrayList<>();
	protected int stagedBlocks;

	private final List<BlockWork.Undo> blockUndo = new ArrayList<>();
	private final List<BlockWork.BlockEntityUndo> blockEntityUndo = new ArrayList<>();
	private final List<BlockPos> restored = new ArrayList<>();
	private final int[] blockEntityCounts = new int[2];
	private int blocks;
	private boolean started;
	private boolean applied;
	private boolean committed;

	protected StagedBlocks(ServerLevel level, BlockReturn returning) {
		this.level = level;
		this.returning = returning;
	}

	/** The journal that asks for the writes and does not record them; null if every journal records them. */
	@Nullable
	protected BlockJournal.Source writer() {
		return null;
	}

	/** The step stands: what was kept for it may go. */
	protected void settled() {}

	@Override
	public boolean ready() {
		return unloaded().isEmpty();
	}

	@Override
	public final List<ChunkPos> unloaded() {
		List<ChunkPos> missing = new ArrayList<>(unloaded);
		// what is written into a chunk that left memory since is lost
		missing.addAll(returning.unloaded());
		return List.copyOf(missing);
	}

	@Override
	public final int blocks() {
		return applied ? blocks : stagedBlocks;
	}

	@Override
	public final int blockEntities() {
		return blockEntityCounts[0];
	}

	@Override
	public final int leftOut() {
		return blockEntityCounts[1];
	}

	@Override
	public final AtomicRollbackJournal.Entry asJournalEntry(String id) {
		return AtomicRollbackJournal.entry(id, this::apply, this::undo);
	}

	private void apply() {
		if (!ready()) {
			throw new IllegalStateException("The block restore is not ready: its session is closed, or chunks are not loaded: "
					+ unloaded());
		}
		if (started) {
			throw new IllegalStateException("A block restore applies once");
		}
		started = true;
		returning.prepare();
		blocks = returning.writeBlocks(writer(), blockUndo, restored);
		returning.writeContents(blockEntityUndo, blockEntityCounts);
		OpenMenus.closeNear(level.getServer(), blockUndo, blockEntityUndo);
		applied = true;
	}

	private void undo() {
		if (committed) {
			return;
		}
		Recovery recovery = new Recovery();
		recovery.attempt(() -> OpenMenus.closeNear(level.getServer(), blockUndo, blockEntityUndo));
		recovery.attempt(() -> BlockWork.undoBlockEntities(blockEntityUndo));
		recovery.attempt(() -> BlockWork.undo(blockUndo, writer()));
		restored.clear();
		blocks = 0;
		blockEntityCounts[0] = 0;
		blockEntityCounts[1] = 0;
		applied = false;
		recovery.throwIfFailed();
	}

	@Override
	public final void commit() {
		if (!applied || committed) {
			return;
		}
		committed = true;
		blockUndo.clear();
		blockEntityUndo.clear();
		settled();
		BlockWork.wake(level, restored);
		restored.clear();
		returning.finish();
	}
}
