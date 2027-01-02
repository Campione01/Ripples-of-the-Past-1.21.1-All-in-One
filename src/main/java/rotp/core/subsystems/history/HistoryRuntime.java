package rotp.core.subsystems.history;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.ChainSession;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.RangedMarkRequest;
import rotp.core.api.history.RangedMarkSession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.event.HistorySessionClosedEvent;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.subsystems.history.apply.MadeBeings;
import rotp.core.subsystems.history.apply.PlayerWork;
import rotp.core.subsystems.history.area.AreaRuntime;
import rotp.core.subsystems.history.copy.ReloadProof;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.HistoryImagePool;
import rotp.core.subsystems.history.items.ItemWatcher;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.SavedDataJournal;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.pending.PendingWork;
import rotp.core.subsystems.history.session.AbstractSession;
import rotp.core.subsystems.history.session.ChainSessionImpl;
import rotp.core.subsystems.history.session.EntityLedger;
import rotp.core.subsystems.history.session.RangedMarkSessionImpl;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.world.InMemoryEntities;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The world-history service of one running server: its sessions, its safe point, and pending work from rewinds.
 * It exists from the server's start to its stop. Server thread only.
 */
public final class HistoryRuntime implements SavedDataJournal.Listener {
	private static final Logger LOGGER = LogUtils.getLogger();

	@Nullable private static volatile HistoryRuntime current;
	/** Whether any session is open. Read by the event handlers before anything else. */
	public static volatile boolean anySession;
	/** Whether a rewind is stopping entities that nobody asked for from joining. */
	public static volatile boolean guardingJoins;
	/** Whether a whole-world session is open whose rewind reaches only chunks near players. */
	public static volatile boolean anyNearPlayers;
	/** Whether a whole-world session is open whose rewind reaches a square of chunks. */
	public static volatile boolean anySquare;

	/** How many checkpoint chains may run at once: each samples the world every step. */
	private static final int MAX_CHAINS = 2;

	public final MinecraftServer server;
	public final HistoryImagePool images = new HistoryImagePool();
	/** The noted places and the area writes. */
	public final AreaRuntime areas;
	/** Who has which items, while somebody needs to know. */
	public final ItemWatcher items;
	public final MadeBeings madeBeings = new MadeBeings(this);
	private final Set<WholeWorldSessionImpl> failedSamples = new LinkedHashSet<>();
	private final Set<WholeWorldSessionImpl> pinned = new HashSet<>();
	private final List<Runnable> afterRewind = new ArrayList<>();
	/** Whole-world sessions, the checkpoints of the chains among them. */
	private final List<WholeWorldSessionImpl> wholeWorld = new ArrayList<>();
	private final List<RangedMarkSessionImpl> ranged = new ArrayList<>();
	private final List<ChainSessionImpl> chains = new ArrayList<>();
	/**
	 * The world's own time in ticks: it goes on with the server and is set back by a whole-world rewind to what it was
	 * at the mark. The game time is not rewound, so it cannot say how old a checkpoint's state is.
	 */
	private long worldClock;
	private final ArrayDeque<Runnable> safePointWork = new ArrayDeque<>();
	/** What a chunk's patch or a being put back leaves to be done once the tick is over. */
	private final ArrayDeque<Runnable> leftForTickEnd = new ArrayDeque<>();
	private boolean stopping;
	private boolean atSafePoint;
	private int safePointSerial;
	private boolean applying;
	private int applySerial;
	/** The parts of whole-world rewinds that run now, one inside the other. */
	private int worldRewinds;
	private final List<Runnable> afterApply = new ArrayList<>();
	private final Set<Entity> ownWork = Collections.newSetFromMap(new IdentityHashMap<>());
	@Nullable private List<ItemEntity> caught;
	/** The player reload in flight; the respawn listeners read it. */
	@Nullable public PlayerWork.Reload reloading;
	/** Saved data names whose mod was seen to hold the object: never replaced again in this run. */
	private final Set<String> heldSavedData = Collections.synchronizedSet(new HashSet<>());
	private final Set<UUID> pendingLogins = new LinkedHashSet<>();
	private final PendingWork.Relief pendingRelief = new PendingWork.Relief();
	private boolean budgetCheck;
	private int ticks;

	private HistoryRuntime(MinecraftServer server) {
		this.server = server;
		this.areas = new AreaRuntime(this);
		this.items = new ItemWatcher(server);
	}

	// ---- life

	public static void serverStarting(MinecraftServer server) {
		HistoryRuntime runtime = new HistoryRuntime(server);
		current = runtime;
		reset();
		SavedDataJournal.setListener(runtime);
	}

	/** Nothing of a stopped server stays reachable from here. */
	public static void serverStopped(MinecraftServer server) {
		HistoryRuntime runtime = current;
		if (runtime != null && runtime.server == server) {
			try {
				runtime.serverStopping();
				runtime.areas.stopped();
			}
			finally {
				current = null;
				reset();
				SavedDataJournal.setListener(null);
			}
		}
	}

	private static void reset() {
		ReloadProof.clear();
		BlockJournal.clear();
		BlockJournal.generating = 0;
		EntityLedger.generated = 0;
		SavedDataJournal.active = false;
		PendingStore.clearFlags();
		AreaRuntime.resetFlags();
		ItemWatcher.resetFlags();
		anySession = false;
		guardingJoins = false;
		anyNearPlayers = false;
		anySquare = false;
	}

	/** The runtime of the running server, on its thread; null for any other server, thread or time. */
	@Nullable
	public static HistoryRuntime of(@Nullable MinecraftServer server) {
		HistoryRuntime runtime = current;
		return runtime != null && runtime.server == server && server.isSameThread() && server.isRunning() ? runtime : null;
	}

	/** For the event handlers, which already know their thread and server. */
	@Nullable
	public static HistoryRuntime current() {
		return current;
	}

	public void serverStopping() {
		// the world is saved after this, and a chunk already carries the number of its patch
		stopping = true;
		finishTickWork();
		pendingRelief.cancel();
		for (ChainSessionImpl chain : List.copyOf(chains)) {
			closeChain(chain, HistoryCloseReason.SERVER_STOPPING);
		}
		for (AbstractSession session : sessions()) {
			close(session, HistoryCloseReason.SERVER_STOPPING);
		}
		safePointWork.clear();
		pendingLogins.clear();
		failedSamples.clear();
		boolean strict = !FMLEnvironment.production || server instanceof GameTestServer;
		areas.stop(strict);
		images.finish(strict, LOGGER::error);
	}

	// ---- sessions

	private List<AbstractSession> sessions() {
		List<AbstractSession> all = new ArrayList<>(wholeWorld.size() + ranged.size());
		all.addAll(wholeWorld);
		all.addAll(ranged);
		return all;
	}

	/** What add-ons opened: a chain is listed as itself, not as its checkpoints. */
	public List<HistorySession> openSessions() {
		List<HistorySession> open = new ArrayList<>();
		for (WholeWorldSessionImpl session : wholeWorld) {
			if (!session.chained()) {
				open.add(session);
			}
		}
		open.addAll(ranged);
		open.addAll(chains);
		return List.copyOf(open);
	}

	public List<WholeWorldSessionImpl> wholeWorldSessions() {
		return wholeWorld;
	}

	public Optional<HistorySession> find(UUID id) {
		for (HistorySession session : openSessions()) {
			if (session.id().equals(id)) {
				return Optional.of(session);
			}
		}
		return Optional.empty();
	}

	public long worldClock() {
		return worldClock;
	}

	/** A rewind of the session was committed: the world's own time is the mark's again. */
	public void rewoundTo(WholeWorldSessionImpl session) {
		worldClock = session.worldClockAtMark();
		areas.rewoundTo(session);
	}

	/**
	 * The last thing a committed whole-world rewind does, after its listeners were told.
	 *
	 * @param request  what took effect: whom a rule exempts is among its untouched
	 * @param rewinder who rewound, as the rules were told
	 */
	public void worldRewound(WholeWorldSessionImpl session, RewindRequest request, Rewinder rewinder) {
		areas.worldRewound(session, request, rewinder);
	}

	/** The whole-world sessions add-ons hold, without the chains' checkpoints. */
	public int ownSessionCount() {
		int count = 0;
		for (WholeWorldSessionImpl session : wholeWorld) {
			if (!session.chained()) {
				count++;
			}
		}
		return count;
	}

	/** Whether add-ons hold as many whole-world sessions as the server allows; one of a square does not count. */
	public boolean atSessionLimit() {
		return wholeWorld.stream().filter(session -> !session.chained() && !session.ofSquare()).count()
				>= HistorySettings.maxSessions();
	}

	public int entityCount() {
		int entities = 0;
		for (ServerLevel level : server.getAllLevels()) {
			entities += InMemoryEntities.count(level);
		}
		return entities;
	}

	public void sessionsChanged() {
		refreshFlags();
	}

	@Nullable
	public BlockJournal.Source journalOf(UUID sessionId) {
		for (AbstractSession session : sessions()) {
			if (session.id().equals(sessionId)) {
				return session;
			}
		}
		return null;
	}

	public HistoryRefusal canOpenWholeWorld() {
		if (!HistorySettings.wholeWorldEnabled()) {
			return HistoryRefusal.DISABLED;
		}
		if (atSessionLimit()) {
			return HistoryRefusal.SESSION_LIMIT;
		}
		if (isMemoryFull()) {
			return HistoryRefusal.BUDGET;
		}
		return entityCount() > HistorySettings.maxEntitiesAtMark() ? HistoryRefusal.ENTITY_LIMIT : HistoryRefusal.NONE;
	}

	private boolean isMemoryFull() {
		return wholeWorldBytes() >= HistorySettings.maxMemoryBytes();
	}

	public OpenResult<ChainSession> openChain(ChainRequest request) {
		if (!HistorySettings.wholeWorldEnabled()) {
			return OpenResult.refused(HistoryRefusal.DISABLED);
		}
		if (chains.size() >= MAX_CHAINS) {
			return OpenResult.refused(HistoryRefusal.SESSION_LIMIT);
		}
		ChainSessionImpl chain = new ChainSessionImpl(this, request);
		chains.add(chain);
		return OpenResult.opened(chain);
	}

	/** A checkpoint of a chain: a whole-world session that is marked at this tick's end like any other. */
	public WholeWorldSessionImpl openChained(ChainSessionImpl chain, WholeWorldRequest request, long clock) {
		WholeWorldSessionImpl session = new WholeWorldSessionImpl(this, request, chain, clock);
		wholeWorld.add(session);
		refreshFlags();
		return session;
	}

	public static HistoryRefusal checkpointRefusal(@Nullable ChainSession chain) {
		return chain instanceof ChainSessionImpl impl ? impl.checkpointRefusal() : HistoryRefusal.NO_CHECKPOINT;
	}

	public static HistoryRefusal rewindRefusal(@Nullable ChainSession chain) {
		return chain instanceof ChainSessionImpl impl ? impl.rewindRefusal() : HistoryRefusal.NO_CHECKPOINT;
	}

	public void closeChain(ChainSessionImpl chain, HistoryCloseReason reason) {
		if (!pinned.isEmpty()) {
			afterRewind.add(() -> closeChain(chain, reason));
			return;
		}
		if (!chains.remove(chain)) {
			return;
		}
		chain.closed(reason);
		postClosed(chain, reason);
	}

	/** What the chains' checkpoints hold together. */
	public long chainBytes() {
		// one list for every whole-world session: those that add-ons hold bear it, or the chains if there are none
		long bytes = images.chainBytes() + (ownSessionCount() == 0 ? items.moves.bytes() : 0L);
		for (WholeWorldSessionImpl session : wholeWorld) {
			if (session.chained()) {
				bytes += session.bytes();
			}
		}
		return bytes;
	}

	public OpenResult<WholeWorldSession> openWholeWorld(WholeWorldRequest request) {
		HistoryRefusal refusal = request.square() == null ? canOpenWholeWorld()
				: isMemoryFull() ? HistoryRefusal.BUDGET : HistoryRefusal.NONE;
		if (refusal != HistoryRefusal.NONE) {
			return OpenResult.refused(refusal);
		}
		WholeWorldSessionImpl session = new WholeWorldSessionImpl(this, request);
		wholeWorld.add(session);
		refreshFlags();
		return OpenResult.opened(session);
	}

	public OpenResult<RangedMarkSession> openRangedMark(ServerLevel level, RangedMarkRequest request) {
		RangedMarkSessionImpl session = new RangedMarkSessionImpl(this, level, request);
		ranged.add(session);
		BlockJournal.add(session);
		refreshFlags();
		return OpenResult.opened(session);
	}

	public void close(AbstractSession session, HistoryCloseReason reason) {
		if (session.state() == HistorySession.State.CLOSED) {
			return;
		}
		if (pinned.contains(session)) {
			afterRewind.add(() -> close(session, reason));
			return;
		}
		if (applying) {
			// a rewind is writing from this session's data, or into another session's journal
			afterApply.add(() -> close(session, reason));
			return;
		}
		// a chain's checkpoint is its chain's business: nobody else is told that one came or went
		boolean checkpoint = session instanceof WholeWorldSessionImpl whole && whole.chained();
		wholeWorld.remove(session);
		ranged.remove(session);
		BlockJournal.remove(session);
		session.closed(reason);
		refreshFlags();
		if (!checkpoint) {
			postClosed(session, reason);
		}
	}

	private void postClosed(HistorySession session, HistoryCloseReason reason) {
		try {
			NeoForge.EVENT_BUS.post(new HistorySessionClosedEvent(server, session, reason));
		}
		catch (RuntimeException exception) {
			LOGGER.error("World history: a listener failed when session {} of {} closed", session.id(), session.source(),
					exception);
		}
	}

	/** Closes every whole-world session: the world passed a point no rewind may cross. */
	public int barrier(ResourceLocation cause) {
		areas.forgetRecentPast();
		List<WholeWorldSessionImpl> open = List.copyOf(wholeWorld);
		int own = ownSessionCount();
		// a chain's checkpoints go too; the chain itself goes on and takes new ones on this side of the barrier
		for (WholeWorldSessionImpl session : open) {
			close(session, HistoryCloseReason.BARRIER);
		}
		if (!open.isEmpty()) {
			LOGGER.info("World history: {} closed {} whole-world session(s) and {} checkpoint(s)", cause, own,
					open.size() - own);
		}
		return own;
	}

	/**
	 * After a session rewound: a mark set later lies in a future that is gone.
	 *
	 * @param rewinder who is turning time back
	 * @param whose which of the later marks
	 */
	public void closeMarksAfter(AbstractSession rewound, @Nullable UUID rewinder, Predicate<HistorySession> whose) {
		for (AbstractSession session : sessions()) {
			if (session instanceof WholeWorldSessionImpl mark && mark.request().survivesRewinds()
					&& (rewinder == null || !rewinder.equals(mark.owner()))) {
				continue;
			}
			if (session != rewound && session.markGameTime() > rewound.markGameTime() && whose.test(session)) {
				close(session, HistoryCloseReason.MARK_UNDONE);
			}
		}
	}

	/** The list of moves was cut at the mark of a session that rewound: where the later marks that stand begin in it now. */
	public void movesCutAt(WholeWorldSessionImpl rewound) {
		List<WholeWorldSessionImpl> later = wholeWorld.stream().filter(session -> session != rewound
				&& session.state() == HistorySession.State.OPEN && !items.moves.hasOwnHistory(session)
				&& session.movesAtMark() > rewound.movesAtMark()).toList();
		if (!later.isEmpty()) {
			items.moves.sortSince(rewound.movesAtMark());
			later.forEach(session -> session.movesAtMark(
					items.moves.firstAfter(rewound.movesAtMark(), session.markGameTime())));
		}
	}

	private void refreshFlags() {
		anySession = !wholeWorld.isEmpty() || !ranged.isEmpty();
		boolean savedData = false;
		boolean near = false;
		boolean square = false;
		for (WholeWorldSessionImpl session : wholeWorld) {
			savedData |= !session.ofSquare();
			near |= session.request().range() == WholeWorldRequest.Range.NEAR_PLAYERS;
			square |= session.ofSquare();
		}
		SavedDataJournal.active = savedData;
		anyNearPlayers = near;
		anySquare = square;
		items.keepMovesFor(wholeWorld);
	}

	/** What the whole-world sessions add-ons hold take together; the chains have a cap of their own. */
	public long wholeWorldBytes() {
		long bytes = images.ownBytes() + (ownSessionCount() > 0 ? items.moves.bytes() : 0L);
		for (WholeWorldSessionImpl session : wholeWorld) {
			if (!session.chained()) {
				bytes += session.bytes();
			}
		}
		return bytes;
	}

	public void wentOverBudget(AbstractSession session) {
		budgetCheck = true;
	}

	// ---- the tick's end

	public void tickEnd() {
		BlockJournal.generating = 0;
		EntityLedger.generated = 0;
		ticks++;
		worldClock++;
		// before anything is marked: a mark has to hold it
		finishTickWork();
		items.look();
		closeFailedSamples();
		for (AbstractSession session : sessions()) {
			try {
				session.completeSamples();
			}
			catch (RuntimeException exception) {
				LOGGER.error("World history: completing the samples of session {} of {} failed", session.id(), session.source(),
						exception);
				close(session, HistoryCloseReason.FAILED);
			}
		}
		for (ChainSessionImpl chain : List.copyOf(chains)) {
			chain.tick();
		}
		for (WholeWorldSessionImpl session : List.copyOf(wholeWorld)) {
			if (session.state() == HistorySession.State.OPENING) {
				mark(session);
			}
		}
		closeFailedSamples();
		ChainSessionImpl.keepToCap(this, chains);
		if (budgetCheck) {
			budgetCheck = false;
			for (AbstractSession session : sessions()) {
				if (session.overBudget()) {
					close(session, HistoryCloseReason.BUDGET);
				}
			}
		}
		if (!pendingLogins.isEmpty()) {
			servePendingLogins();
		}
		pendingRelief.tick(server, ticks);
		areas.tick();
		runSafePointWork();
		finishTickWork();
		// last: a moment that is remembered has to hold what the work of this tick did
		areas.tickOver();
	}

	private void finishTickWork() {
		Runnable work;
		while ((work = leftForTickEnd.poll()) != null) {
			try {
				work.run();
			}
			catch (RuntimeException exception) {
				LOGGER.error("World history: work left for the end of the tick failed", exception);
			}
		}
	}

	private void runSafePointWork() {
		if (safePointWork.isEmpty()) {
			return;
		}
		atSafePoint = true;
		try {
			Runnable work;
			while ((work = safePointWork.poll()) != null) {
				safePointSerial++;
				try {
					work.run();
				}
				catch (RuntimeException exception) {
					LOGGER.error("World history: work queued for the safe point failed", exception);
				}
				finally {
					areas.workDone();
					items.workDone();
					pinned.clear();
					if (!afterRewind.isEmpty()) {
						List<Runnable> deferred = List.copyOf(afterRewind);
						afterRewind.clear();
						deferred.forEach(Runnable::run);
					}
					closeFailedSamples();
				}
			}
		}
		finally {
			atSafePoint = false;
		}
	}

	private void mark(WholeWorldSessionImpl session) {
		long start = System.nanoTime();
		try {
			session.sample(server);
		}
		catch (RuntimeException exception) {
			LOGGER.error("World history: the mark of session {} of {} failed", session.id(), session.source(), exception);
			close(session, HistoryCloseReason.FAILED);
			return;
		}
		if (session.state() != HistorySession.State.OPEN) return;
		if (session.overBudget()) {
			close(session, HistoryCloseReason.BUDGET);
			return;
		}
		BlockJournal.add(session);
		LOGGER.debug("World history: session {} of {} marked in {} ms: {}", session.id(), session.source(),
				(System.nanoTime() - start) / 1_000_000L, session.usage());
	}

	public void runAtSafePoint(Runnable work) {
		safePointWork.add(work);
	}

	/** Unlike what waits for the safe point this is owed to the world: it also runs if the server stops before the tick is over. */
	public void finishThisTick(Runnable work) {
		leftForTickEnd.add(work);
		if (stopping) {
			finishTickWork();
		}
	}

	public boolean atSafePoint() {
		return atSafePoint;
	}

	public int safePointSerial() {
		return safePointSerial;
	}

	// ---- a rewind in progress

	public boolean applying() {
		return applying;
	}

	/**
	 * Whether a whole-world rewind is being staged, applied, taken back or committed. It takes everything back to its
	 * mark, what an area write holds over the rewinds of others included: that is written once more at its end
	 * ({@link #worldRewound}). So a rule that keeps such cells and beings out of a rewind answers no to this one. The
	 * rewind of a square is none: nothing is written again after it, so what is held stays as it is.
	 */
	public boolean rewindingWorld() {
		return worldRewinds > 0;
	}

	/** Runs a part of a session's rewind, see {@link #rewindingWorld}. */
	public <T> T inRewindOf(WholeWorldSessionImpl session, Supplier<T> part) {
		int one = session.ofSquare() ? 0 : 1;
		worldRewinds += one;
		try {
			return part.get();
		}
		finally {
			worldRewinds -= one;
		}
	}

	// The outer journal can still roll back after endApply, until the safe-point callback returns.
	public void pinForRewind(WholeWorldSessionImpl session) {
		pinned.add(session);
	}

	public void sampleFailed(WholeWorldSessionImpl session) {
		failedSamples.add(session);
	}

	private void closeFailedSamples() {
		if (!failedSamples.isEmpty()) {
			List<WholeWorldSessionImpl> failed = List.copyOf(failedSamples);
			failedSamples.clear();
			for (WholeWorldSessionImpl session : failed) close(session, HistoryCloseReason.FAILED);
		}
	}

	public void beginApply() {
		applying = true;
		applySerial++;
	}

	/** The number of the last apply: of a rewind, of an area write, or of taking one back. */
	public int applySerial() {
		return applySerial;
	}

	public void endApply() {
		applying = false;
		guardJoins(false);
		ownWork.clear();
		if (!afterApply.isEmpty()) {
			List<Runnable> deferred = List.copyOf(afterApply);
			afterApply.clear();
			deferred.forEach(Runnable::run);
		}
	}

	/**
	 * While on, an entity that joins a level is stopped. It is on only while a rewind takes entities out, where what
	 * joins is what they drop on removal (a container cart's contents): the mark's copy holds those items again.
	 * Players, entities read from a chunk and a new chunk's own entities are never stopped.
	 */
	public void guardJoins(boolean on) {
		guardingJoins = on;
		caught = null;
	}

	/** Until {@link #guardJoins} is turned off, an item that would fall into the world is put into the list instead. */
	public void catchItems(List<ItemEntity> into) {
		guardingJoins = true;
		caught = into;
	}

	public boolean stopsJoin(Entity entity, boolean fromDisk) {
		if (!guardingJoins || fromDisk || EntityLedger.generated != 0 || entity instanceof ServerPlayer) {
			return false;
		}
		if (caught == null) {
			return true;
		}
		return entity instanceof ItemEntity item && caught.add(item);
	}

	/**
	 * An entity the rewind in progress takes out or puts in. To the session that rewinds this is no change since its
	 * mark; to every other session it is one.
	 */
	public void ownWork(Entity entity) {
		ownWork.add(entity);
	}

	public boolean isOwnWork(Entity entity) {
		return ownWork.contains(entity);
	}

	// ---- what the event handlers pass on

	private void sampleAll(Consumer<WholeWorldSessionImpl> update) {
		for (WholeWorldSessionImpl session : wholeWorld) {
			if (!session.recording()) continue;
			try {
				update.accept(session);
			}
			catch (RuntimeException exception) {
				session.failSample(exception);
			}
		}
	}

	public void beforePatch(ServerLevel level, LevelChunk chunk) {
		sampleAll(session -> session.beforePatch(level, chunk));
	}

	public void staleCopy(Entity entity) {
		sampleAll(session -> session.staleCopy(entity));
	}

	public void chunkLoaded(ServerLevel level, LevelChunk chunk) {
		sampleAll(session -> session.chunkLoaded(level, chunk));
		for (RangedMarkSessionImpl session : ranged) {
			session.chunkLoaded(level, chunk);
		}
	}

	public void chunkUnloaded(ServerLevel level, LevelChunk chunk) {
		sampleAll(session -> session.chunkUnloaded(level, chunk));
		for (RangedMarkSessionImpl session : ranged) {
			session.chunkUnloaded(level, chunk);
		}
	}

	public void chunkWatched(ServerLevel level, long chunk) {
		sampleAll(session -> session.chunkWatched(level, chunk));
	}

	public void entityJoined(Entity entity, boolean fromDisk) {
		sampleAll(session -> session.entityJoined(entity, fromDisk));
	}

	public void entityLeft(Entity entity) {
		sampleAll(session -> session.entityLeft(entity));
	}

	public void turned(Entity from, Entity into) {
		sampleAll(session -> session.turned(from.getUUID(), into));
		items.turned(from, into);
	}

	/**
	 * Whoever takes a turn back and makes the old body again calls it, once that stands: a mark set, a place noted or
	 * remembered after the turn knows the creature by the new one only, and would bring that back beside it.
	 *
	 * @param former the id it had last, whether or not that body is still there
	 */
	public void goesOnAs(UUID former, Entity into) {
		sampleAll(session -> session.turned(former, into));
		areas.turnedBack(former, into);
	}

	public void chunkEntered(Entity entity) {
		sampleAll(session -> session.chunkEntered(entity));
	}

	public void protectedEntityStored(Entity entity) {
		for (WholeWorldSessionImpl session : wholeWorld) {
			session.protectedEntityStored(entity.getUUID());
		}
	}

	public void playerLoggedIn(ServerPlayer player) {
		if (PendingStore.anyPlayer) {
			PendingStore store = PendingStore.existingGlobal(server);
			if (store != null && store.player(player.getUUID()) != null) {
				// he is put back first, at this tick's end; the sessions sample him then
				pendingLogins.add(player.getUUID());
				return;
			}
		}
		sampleAll(session -> session.playerLoggedIn(player));
	}

	public void playerLoggedOut(ServerPlayer player) {
		pendingLogins.remove(player.getUUID());
		for (WholeWorldSessionImpl session : List.copyOf(wholeWorld)) {
			if (session.request().closeOnOwnerLogout() && player.getUUID().equals(session.owner())) {
				close(session, HistoryCloseReason.OWNER_LOGOUT);
			}
		}
	}

	public void levelUnloaded(ServerLevel level) {
		pendingRelief.cancel(level);
		items.forget(level);
		if (!anySession) {
			return;
		}
		for (WholeWorldSessionImpl session : List.copyOf(wholeWorld)) {
			if (session.levels.containsKey(level.dimension())) {
				close(session, HistoryCloseReason.LEVEL_UNLOADED);
			}
		}
		for (RangedMarkSessionImpl session : List.copyOf(ranged)) {
			if (session.dimension().equals(level.dimension())) {
				close(session, HistoryCloseReason.LEVEL_UNLOADED);
			}
		}
	}

	// a player who was offline when the world was rewound, and logs in before the world's next save
	private void servePendingLogins() {
		List<UUID> logins = List.copyOf(pendingLogins);
		pendingLogins.clear();
		PendingStore store = PendingStore.existingGlobal(server);
		for (UUID uuid : logins) {
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			EntityImage image = store != null ? store.player(uuid) : null;
			if (player == null) {
				continue;
			}
			if (image != null) {
				// whatever comes of it: the player goes on from here, and no later save may write this over it
				store.removePlayer(uuid);
				player = PlayerWork.reloadAtLogin(this, player, image);
				items.forget(uuid);
			}
			ServerPlayer restored = player;
			sampleAll(session -> session.playerLoggedIn(restored));
		}
		PendingStore.refreshFlags(server);
	}

	// ---- world saved data

	public boolean isHeldSavedData(String name) {
		return heldSavedData.contains(name);
	}

	@Nullable
	private ServerLevel levelOf(DimensionDataStorage storage) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getDataStorage() == storage) {
				return level;
			}
		}
		return null;
	}

	@Override
	public void firstFetch(DimensionDataStorage storage, String name, @Nullable SavedData loaded) {
		if (wholeWorld.isEmpty() || !server.isSameThread()) {
			return;
		}
		ServerLevel level = levelOf(storage);
		SavedDataJournal.Entry entry = ((SavedDataJournal.Storage) storage).jojo_ripples$historyEntries().get(name);
		if (level != null && entry != null) {
			sampleAll(session -> session.savedDataFirstFetched(level, name, loaded, entry.fetches));
		}
	}

	@Override
	public void created(DimensionDataStorage storage, String name) {
		firstFetch(storage, name, null);
	}

	@Override
	public void retiredChanged(SavedData object, SavedDataJournal.Retired retired) {
		if (!server.isSameThread()) {
			server.execute(() -> retiredChanged(object, retired));
			return;
		}
		SavedDataJournal.Retirable mark = (SavedDataJournal.Retirable) object;
		if (mark.jojo_ripples$retired() != retired) {
			return;
		}
		// its mod goes on with the object it holds: give that object back to the storage so that it is saved, and
		// leave the name alone from now on
		mark.jojo_ripples$retire(null);
		((SavedDataJournal.Storage) retired.storage()).jojo_ripples$historyCache().put(retired.name(), object);
		if (heldSavedData.add(retired.name())) {
			LOGGER.warn("World history: saved data {} is held by its mod and cannot be rewound; its present state is"
					+ " kept. Add it to savedDataDenyList in {} to silence this.", retired.name(), HistorySettings.FILE_NAME);
		}
	}
}
