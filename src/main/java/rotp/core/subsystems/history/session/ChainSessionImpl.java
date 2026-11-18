package rotp.core.subsystems.history.session;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.ChainSession;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistoryUsage;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * A chain of checkpoints. Each checkpoint is a whole-world session of its own, with its own mark, journal and entity
 * ledger, so a rewind to one is the whole-world rewind as it is and nothing of it had to be written again. The price
 * is the block journals: a block changed in the chain's span is kept once by every checkpoint older than the change.
 * The chain has a cap of its own and drops its oldest checkpoints at it.
 */
public final class ChainSessionImpl implements ChainSession {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int NEED_CHECK_TICKS = 20;

	private final HistoryRuntime runtime;
	private final UUID id = UUID.randomUUID();
	private final ChainRequest request;
	private State state = State.OPEN;
	@Nullable private HistoryCloseReason closeReason;
	/** Oldest first. */
	private final ArrayDeque<WholeWorldSessionImpl> checkpoints = new ArrayDeque<>();
	private boolean needed;
	private int ticks;
	@Nullable private WholeWorldSessionImpl landing;
	private int landingTicks;
	private boolean entityLimitTold;
	private boolean capTold;

	public ChainSessionImpl(HistoryRuntime runtime, ChainRequest request) {
		this.runtime = runtime;
		this.request = request;
	}

	// ---- the session

	@Override
	public UUID id() {
		return id;
	}

	@Override
	public ResourceLocation source() {
		return request.source();
	}

	@Override
	@Nullable
	public UUID owner() {
		return null;
	}

	@Override
	public State state() {
		return state;
	}

	@Override
	@Nullable
	public HistoryCloseReason closeReason() {
		return closeReason;
	}

	/** The mark of the oldest checkpoint; -1 while there is none. */
	@Override
	public long markGameTime() {
		WholeWorldSessionImpl oldest = checkpoints.peekFirst();
		return oldest != null ? oldest.markGameTime() : -1L;
	}

	@Override
	public HistoryUsage usage() {
		long bytes = 0L;
		int blocks = 0;
		int entities = 0;
		int blockEntities = 0;
		int players = 0;
		int chunks = 0;
		int savedData = 0;
		for (WholeWorldSessionImpl checkpoint : checkpoints) {
			HistoryUsage usage = checkpoint.usage();
			bytes += usage.bytes();
			blocks += usage.journalledBlocks();
			entities += usage.entities();
			blockEntities += usage.blockEntities();
			players += usage.players();
			chunks += usage.chunks();
			savedData += usage.savedData();
		}
		return new HistoryUsage(bytes, blocks, entities, blockEntities, players, chunks, savedData);
	}

	@Override
	public void close() {
		runtime.closeChain(this, HistoryCloseReason.EXPLICIT);
	}

	/** Frees the chain. The runtime calls it, nobody else. */
	public void closed(HistoryCloseReason reason) {
		state = State.CLOSED;
		closeReason = reason;
		dropAll();
		if (landing != null) {
			runtime.close(landing, reason);
			landing = null;
		}
	}

	// ---- the chain

	@Override
	public boolean running() {
		return state == State.OPEN && needed;
	}

	@Override
	public int checkpoints() {
		return checkpoints.size();
	}

	@Override
	public boolean canRewind() {
		return target() != null;
	}

	@Override
	public int landingAge() {
		WholeWorldSessionImpl target = target();
		return target != null ? (int) (runtime.worldClock() - target.worldClockAtMark()) : -1;
	}

	// the newest checkpoint that is old enough
	@Nullable
	private WholeWorldSessionImpl target() {
		if (state != State.OPEN) {
			return null;
		}
		long clock = runtime.worldClock();
		WholeWorldSessionImpl found = null;
		for (WholeWorldSessionImpl checkpoint : checkpoints) {
			if (checkpoint.state() == State.OPEN && clock - checkpoint.worldClockAtMark() >= request.depthTicks()) {
				found = checkpoint;
			}
		}
		return found;
	}

	/** At the tick's end, before the marks of this tick are taken. */
	public void tick() {
		if (state != State.OPEN) {
			return;
		}
		if (landing != null && ++landingTicks > 1) {
			runtime.close(landing, HistoryCloseReason.EXPLICIT);
			landing = null;
		}
		if (ticks++ % NEED_CHECK_TICKS == 0) {
			needed = HistorySettings.wholeWorldEnabled() && isNeeded();
		}
		checkpoints.removeIf(checkpoint -> checkpoint.state() == State.CLOSED);
		if (!needed) {
			dropAll();
			return;
		}
		long clock = runtime.worldClock();
		WholeWorldSessionImpl newest = checkpoints.peekLast();
		if (newest == null || clock - newest.worldClockAtMark() >= request.stepTicks()) {
			takeCheckpoint(clock);
		}
		trim(clock);
	}

	private boolean isNeeded() {
		Predicate<ServerPlayer> neededBy = request.neededBy();
		if (neededBy == null) {
			return true;
		}
		for (ServerPlayer player : runtime.server.getPlayerList().getPlayers()) {
			try {
				if (neededBy.test(player)) {
					return true;
				}
			}
			catch (RuntimeException exception) {
				LOGGER.error("World history: the chain of {} could not ask whether {} needs it", request.source(),
						player.getGameProfile().getName(), exception);
			}
		}
		return false;
	}

	private void takeCheckpoint(long clock) {
		if (runtime.entityCount() > HistorySettings.maxEntitiesAtMark()) {
			if (!entityLimitTold) {
				entityLimitTold = true;
				LOGGER.warn("World history: the chain of {} takes no checkpoint while more than {} entities are loaded",
						request.source(), HistorySettings.maxEntitiesAtMark());
			}
			return;
		}
		entityLimitTold = false;
		checkpoints.addLast(runtime.openChained(this, new WholeWorldRequest(request.source(), null, false,
				request.keptSavedData(), request.range()), clock));
	}

	private void trim(long clock) {
		// the newest checkpoint that is old enough is the one a rewind lands on: nothing older is needed
		WholeWorldSessionImpl target = null;
		for (WholeWorldSessionImpl checkpoint : checkpoints) {
			if (clock - checkpoint.worldClockAtMark() >= request.depthTicks()) {
				target = checkpoint;
			}
		}
		while (target != null && checkpoints.peekFirst() != target) {
			runtime.close(checkpoints.pollFirst(), HistoryCloseReason.EXPLICIT);
		}
	}

	/** At the tick's end, after this tick's marks are taken: a new checkpoint is counted with its sample. */
	public void keepToCap() {
		if (state != State.OPEN || checkpoints.isEmpty()) {
			return;
		}
		long cap = HistorySettings.chainMaxBytes();
		boolean over = false;
		while (!checkpoints.isEmpty() && runtime.chainBytes() > cap) {
			over = true;
			runtime.close(checkpoints.pollFirst(), HistoryCloseReason.BUDGET);
		}
		if (over && !capTold) {
			capTold = true;
			LOGGER.warn("World history: the chain of {} is over its cap of {} MiB and dropped its oldest checkpoints;"
					+ " it cannot rewind until it is deep enough again (chainMaxMemoryMiB in {})", request.source(),
					cap / 1_048_576L, HistorySettings.FILE_NAME);
		}
	}

	private void dropAll() {
		for (WholeWorldSessionImpl checkpoint : List.copyOf(checkpoints)) {
			runtime.close(checkpoint, HistoryCloseReason.EXPLICIT);
		}
		checkpoints.clear();
	}

	// ---- its rewind

	@Override
	public RewindTransaction prepareRewind(RewindRequest rewind) {
		WholeWorldSessionImpl target = target();
		if (state != State.OPEN) {
			return new Refused(HistoryRefusal.SESSION_CLOSED);
		}
		if (target == null) {
			return new Refused(HistoryRefusal.NO_CHECKPOINT);
		}
		if (runtime.ownSessionCount() >= HistorySettings.maxSessions()) {
			return new Refused(HistoryRefusal.SESSION_LIMIT);
		}
		return new ChainRewind(target, target.prepareRewind(rewind));
	}

	private void landed(WholeWorldSessionImpl target) {
		checkpoints.remove(target);
		target.leaveChain();
		if (landing != null) {
			runtime.close(landing, HistoryCloseReason.EXPLICIT);
		}
		landing = target;
		landingTicks = 0;
		// the checkpoints after the landing were undone with their future; the ones before it reach further back than
		// the chain is asked to
		dropAll();
		runtime.sessionsChanged();
	}

	@Override
	@Nullable
	public WholeWorldSession takeLanding() {
		WholeWorldSessionImpl taken = landing;
		landing = null;
		return taken;
	}

	private final class ChainRewind implements RewindTransaction {
		private final WholeWorldSessionImpl target;
		private final RewindTransaction inner;

		private ChainRewind(WholeWorldSessionImpl target, RewindTransaction inner) {
			this.target = target;
			this.inner = inner;
		}

		@Override
		public boolean ready() {
			return inner.ready();
		}

		@Override
		public HistoryRefusal refusal() {
			return inner.refusal();
		}

		@Override
		public AtomicRollbackJournal.Entry asJournalEntry(String entryId) {
			return inner.asJournalEntry(entryId);
		}

		@Override
		public void commit() {
			boolean was = inner.committed();
			inner.commit();
			if (!was && inner.committed()) {
				landed(target);
			}
		}

		@Override
		public boolean run() {
			if (!inner.ready()) {
				return false;
			}
			AtomicRollbackJournal.Outcome outcome =
					AtomicRollbackJournal.apply(List.of(inner.asJournalEntry("world_history.chain_rewind")));
			if (!outcome.applied()) {
				LOGGER.error("World history: the rewind of the chain of {} failed and was taken back ({})",
						request.source(), outcome.status(), outcome.failure());
				return false;
			}
			commit();
			return true;
		}

		@Override
		public boolean applied() {
			return inner.applied();
		}

		@Override
		public boolean committed() {
			return inner.committed();
		}

		@Override
		public RewindSummary summary() {
			return inner.summary();
		}
	}

	private record Refused(HistoryRefusal refusal) implements RewindTransaction {
		@Override
		public boolean ready() {
			return false;
		}

		@Override
		public AtomicRollbackJournal.Entry asJournalEntry(String entryId) {
			return AtomicRollbackJournal.entry(entryId, () -> {
				throw new IllegalStateException("The rewind was refused: " + refusal);
			}, () -> {});
		}

		@Override
		public void commit() {}

		@Override
		public boolean run() {
			return false;
		}

		@Override
		public boolean applied() {
			return false;
		}

		@Override
		public boolean committed() {
			return false;
		}

		@Override
		public RewindSummary summary() {
			return RewindSummary.NOTHING;
		}
	}
}
