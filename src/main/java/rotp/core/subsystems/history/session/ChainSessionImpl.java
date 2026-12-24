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
import rotp.core.subsystems.history.image.HistoryImagePool.ChainImages;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * A chain of checkpoints. Each checkpoint is a whole-world session of its own, with its own mark, journal and entity
 * ledger, so a rewind to one is the whole-world rewind as it is and nothing of it had to be written again. The price
 * is the block journals: a block changed in the chain's span is kept once by every checkpoint older than the change.
 * Under pressure we thin the intermediate samples, retaining the newest point old enough to land on.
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
	final ChainImages images = new ChainImages();
	private HistoryRefusal shortage = HistoryRefusal.NO_CHECKPOINT;
	private long nextSample;
	private long pairCap;
	/** The world clock of the last sample the budget did not keep; -1 while there is none. */
	private long budgetMiss = -1L;
	/** The world clock of the last sample too many entities or a failure prevented; -1 while there is none. */
	private long stallAt = -1L;
	/** The world clock of the landing whose dropped successor was tried once more; -1 while there is none. */
	private long retriedFor = -1L;
	private long lastClock = -1L;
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
		long bytes = images.bytes();
		int blocks = 0;
		int entities = 0;
		int blockEntities = 0;
		int players = 0;
		int chunks = 0;
		int savedData = 0;
		for (WholeWorldSessionImpl checkpoint : checkpoints) {
			HistoryUsage usage = checkpoint.usage();
			bytes += checkpoint.bytes();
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

	@Override
	public long landingGameTime() {
		WholeWorldSessionImpl target = target();
		return target != null ? target.markGameTime() : -1L;
	}

	public HistoryRefusal checkpointRefusal() {
		return canRewind() ? HistoryRefusal.NONE : shortage;
	}

	// the newest checkpoint that is old enough
	@Nullable
	private WholeWorldSessionImpl target() {
		if (state != State.OPEN || checkpoints.size() < 2) {
			return null;
		}
		long clock = runtime.worldClock();
		int valid = 0;
		WholeWorldSessionImpl found = null;
		for (WholeWorldSessionImpl checkpoint : checkpoints) {
			if (!checkpoint.recording()) continue;
			valid++;
			if (clock - checkpoint.worldClockAtMark() >= request.depthTicks()) {
				found = checkpoint;
			}
		}
		return valid >= 2 ? found : null;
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
		if (checkpoints.removeIf(checkpoint -> checkpoint.state() == State.CLOSED) && checkpoints.isEmpty()) {
			resetSampling();
		}
		if (!needed) {
			dropAll();
			return;
		}
		long clock = runtime.worldClock();
		// Back at an earlier mark: what was missed, stalled or planned belongs to a future that is gone.
		if (clock < lastClock) resetSampling();
		else if (pairCap > 0L && HistorySettings.chainMaxBytes() > pairCap) {
			nextSample = 0L;
			pairCap = 0L;
		}
		lastClock = clock;
		WholeWorldSessionImpl newest = checkpoints.peekLast();
		// Two-point mode ends once a third point like the newest fits again, but not on the word of a newest point
		// that a later miss contradicts.
		if (newest != null && pairCap > 0L && clock < nextSample && budgetMiss < newest.worldClockAtMark()
				&& (clock - newest.worldClockAtMark()) % request.stepTicks() == 0
				&& runtime.chainBytes() + newest.reclaimableBytes() <= HistorySettings.chainMaxBytes()) {
			nextSample = 0L;
			pairCap = 0L;
		}
		if (clock >= nextSample && (newest == null || clock - newest.worldClockAtMark() >= request.stepTicks())) {
			nextSample = clock + request.stepTicks();
			takeCheckpoint(clock);
		}
	}

	private void resetSampling() {
		nextSample = 0L;
		pairCap = 0L;
		budgetMiss = stallAt = retriedFor = -1L;
		shortage = HistoryRefusal.NO_CHECKPOINT;
		capTold = false;
		entityLimitTold = false;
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
			shortage = HistoryRefusal.ENTITY_LIMIT;
			stallAt = clock;
			if (!entityLimitTold) {
				entityLimitTold = true;
				LOGGER.warn("World history: the chain of {} takes no checkpoint while more than {} entities are loaded",
						request.source(), HistorySettings.maxEntitiesAtMark());
			}
			return;
		}
		entityLimitTold = false;
		if (shortage == HistoryRefusal.ENTITY_LIMIT) shortage = HistoryRefusal.NO_CHECKPOINT;
		checkpoints.addLast(runtime.openChained(this, new WholeWorldRequest(request.source(), null, false,
				request.keptSavedData(), request.range()), clock));
	}

	private void trim(long clock, long cap) {
		var newest = checkpoints.peekLast();
		if (newest != null && newest.closeReason() == HistoryCloseReason.BUDGET) {
			shortage = HistoryRefusal.BUDGET;
			budgetMiss = newest.worldClockAtMark();
		}
		else if (newest != null && newest.closeReason() == HistoryCloseReason.FAILED) {
			stallAt = newest.worldClockAtMark();
		}
		checkpoints.removeIf(checkpoint -> checkpoint.state() == State.CLOSED);
		WholeWorldSessionImpl target = target();
		while (target != null && checkpoints.size() > 2 && checkpoints.peekFirst() != target) {
			if (checkpoints.size() == 3 && newest == checkpoints.getLast() && newest.worldClockAtMark() == clock
					&& clock - target.worldClockAtMark() < 2L * request.depthTicks() && runtime.chainBytes() > cap) {
				long older = checkpoints.getFirst().reclaimableBytes();
				if (runtime.chainBytes() - older > cap && newest.reclaimableBytes() > older) {
					discard(newest, cap);
					// One more try a step later, so a passing peak costs one step; then none before the landing expires,
					// unless a larger budget ends pair mode first.
					long mark = target.worldClockAtMark();
					long deadline = mark + 2L * request.depthTicks();
					if (retriedFor != mark && clock + request.stepTicks() < deadline) {
						retriedFor = mark;
						nextSample = clock + request.stepTicks();
					}
					else {
						nextSample = deadline;
					}
					return;
				}
			}
			runtime.close(checkpoints.removeFirst(), HistoryCloseReason.EXPLICIT);
		}
		// A landing whose successor the budget did not keep expires at twice the depth, whatever is sampled next. While
		// too many entities or failed samples stopped the samples since that miss, the last landing stays usable.
		if (target != null && budgetMiss > target.worldClockAtMark() && budgetMiss > stallAt
				&& clock - target.worldClockAtMark() >= 2L * request.depthTicks()) {
			while (!checkpoints.isEmpty() && checkpoints.getFirst().worldClockAtMark() <= target.worldClockAtMark()) {
				runtime.close(checkpoints.removeFirst(), HistoryCloseReason.BUDGET);
			}
			if (checkpoints.size() < 2) {
				shortage = HistoryRefusal.BUDGET;
				pairCap = 0L;
			}
		}
		if (checkpoints.size() > 1 && shortage == HistoryRefusal.BUDGET) shortage = HistoryRefusal.NO_CHECKPOINT;
		if (checkpoints.size() > 2) pairCap = 0L;
		else if (checkpoints.size() == 2 && pairCap != 0L) {
			schedulePair();
		}
	}

	// Two points: sample when the newest one is a depth old, and at the latest when a landing is to expire, so that a
	// stall at that moment is seen and keeps it.
	private void schedulePair() {
		nextSample = Math.max(nextSample, checkpoints.getLast().worldClockAtMark() + request.depthTicks());
		WholeWorldSessionImpl deep = target();
		if (deep != null && budgetMiss > deep.worldClockAtMark() && budgetMiss > stallAt) {
			nextSample = Math.min(nextSample, deep.worldClockAtMark() + 2L * request.depthTicks());
		}
	}

	private record Cut(ChainSessionImpl chain, WholeWorldSessionImpl point, int priority, long gap) {
		boolean before(@Nullable Cut other) {
			if (other == null || priority != other.priority) return other == null || priority < other.priority;
			if (gap != other.gap) return gap < other.gap;
			if (point.bytes() != other.point.bytes()) return point.bytes() > other.point.bytes();
			return point.worldClockAtMark() < other.point.worldClockAtMark();
		}
	}

	@Nullable
	private Cut cut(long clock, long cap) {
		if (checkpoints.isEmpty()) return null;
		var points = List.copyOf(checkpoints);
		int last = points.size() - 1;
		var newest = points.get(last);
		boolean fresh = newest.worldClockAtMark() == clock;
		// Keep the landing, its successor and the latest sample while three fit.
		Cut best = null;
		for (int i = 2; i < last; i++) {
			long gap = points.get(i + 1).worldClockAtMark() - points.get(i - 1).worldClockAtMark();
			Cut candidate = new Cut(this, points.get(i), 1, gap);
			if (candidate.before(best)) best = candidate;
		}
		if (best != null) return best;
		if (last == 2) {
			var middle = points.get(1);
			// Do not continually replace the only successor before it can mature.
			boolean keepMiddle = newest.worldClockAtMark() - points.getFirst().worldClockAtMark() > request.depthTicks();
			if (fresh && !keepMiddle) {
				long recovered = middle.reclaimableBytes();
				keepMiddle = runtime.chainBytes() - recovered > cap && newest.reclaimableBytes() > recovered;
			}
			return new Cut(this, keepMiddle ? newest : middle, 2, 0);
		}
		if (last == 0) return new Cut(this, newest, 3, 0);
		return new Cut(this, points.getFirst(), fresh ? 4 : 5, 0);
	}

	private void discard(WholeWorldSessionImpl point, long cap) {
		checkpoints.remove(point);
		runtime.close(point, HistoryCloseReason.BUDGET);
		if (point.worldClockAtMark() == runtime.worldClock()) budgetMiss = point.worldClockAtMark();
		if (checkpoints.size() < 2) {
			shortage = HistoryRefusal.BUDGET;
			pairCap = 0L;
			nextSample = runtime.worldClock() + request.stepTicks();
		}
		if (checkpoints.size() == 2) {
			pairCap = cap;
			schedulePair();
		}
		if (!capTold) {
			capTold = true;
			LOGGER.warn("World history: thinning checkpoints of {} at the shared limit of {} bytes", source(), cap);
		}
	}

	/** All chains share the budget. Trim after sampling so a failed candidate cannot displace a valid landing. */
	public static void keepToCap(HistoryRuntime runtime, List<ChainSessionImpl> chains) {
		if (chains.isEmpty()) return;
		long clock = runtime.worldClock();
		long cap = HistorySettings.chainMaxBytes();
		for (ChainSessionImpl chain : chains) chain.trim(clock, cap);
		if (runtime.chainBytes() <= cap) {
			for (ChainSessionImpl chain : chains) {
				if (chain.checkpoints.size() > 2 && chain.checkpoints.getLast().worldClockAtMark() == clock) {
					chain.capTold = false;
				}
			}
			return;
		}
		while (runtime.chainBytes() > cap) {
			Cut best = null;
			for (ChainSessionImpl chain : chains) {
				Cut candidate = chain.cut(clock, cap);
				if (candidate != null && candidate.before(best)) best = candidate;
			}
			if (best == null) break;
			best.chain().discard(best.point(), cap);
		}
	}

	private void dropAll() {
		for (WholeWorldSessionImpl checkpoint : List.copyOf(checkpoints)) {
			runtime.close(checkpoint, HistoryCloseReason.EXPLICIT);
		}
		checkpoints.clear();
		resetSampling();
	}

	// ---- its rewind

	/** Checks whether the current landing can be admitted without staging a rewind. */
	public HistoryRefusal rewindRefusal() {
		if (!runtime.server.isSameThread()) return HistoryRefusal.NOT_SERVER_THREAD;
		if (state != State.OPEN) return HistoryRefusal.SESSION_CLOSED;
		WholeWorldSessionImpl target = target();
		return target == null ? shortage : admission(target);
	}

	@Override
	public RewindTransaction prepareRewind(RewindRequest rewind) {
		WholeWorldSessionImpl target = target();
		if (state != State.OPEN) {
			return new Refused(HistoryRefusal.SESSION_CLOSED, rewind);
		}
		if (target == null) {
			return new Refused(HistoryRefusal.NO_CHECKPOINT, rewind);
		}
		HistoryRefusal refusal = admission(target);
		if (refusal != HistoryRefusal.NONE) return new Refused(refusal, rewind);
		return new ChainRewind(target, target.prepareRewind(rewind));
	}

	private HistoryRefusal admission(WholeWorldSessionImpl target) {
		if (!target.chained() || !target.recording() || state != State.OPEN) return HistoryRefusal.SESSION_CLOSED;
		if (runtime.ownSessionCount() >= HistorySettings.maxSessions()) return HistoryRefusal.SESSION_LIMIT;
		return runtime.wholeWorldBytes() + target.landingCost() > HistorySettings.maxMemoryBytes()
				? HistoryRefusal.BUDGET : HistoryRefusal.NONE;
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
		private HistoryRefusal denied = HistoryRefusal.NONE;

		private ChainRewind(WholeWorldSessionImpl target, RewindTransaction inner) {
			this.target = target;
			this.inner = inner;
		}

		@Override
		public boolean ready() {
			return denied == HistoryRefusal.NONE && inner.ready();
		}

		@Override
		public HistoryRefusal refusal() {
			return denied == HistoryRefusal.NONE ? inner.refusal() : denied;
		}

		@Override
		public RewindRequest request() {
			return inner.request();
		}

		@Override
		public AtomicRollbackJournal.Entry asJournalEntry(String entryId) {
			AtomicRollbackJournal.Entry entry = inner.asJournalEntry(entryId);
			return AtomicRollbackJournal.entry(entryId, () -> {
				if (!admit()) throw new IllegalStateException("Cannot accept landing: " + denied);
				entry.apply().run();
			}, entry.inverse());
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
			if (!admit() || !inner.run()) {
				return false;
			}
			landed(target);
			return true;
		}

		private boolean admit() {
			if (!ready()) return false;
			denied = admission(target);
			return denied == HistoryRefusal.NONE;
		}

		@Override
		public Status status() {
			return denied == HistoryRefusal.NONE ? inner.status() : Status.REFUSED;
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

	private record Refused(HistoryRefusal refusal, RewindRequest request) implements RewindTransaction {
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
