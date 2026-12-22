package rotp.core.subsystems.history.area;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.mixin.history.PersistentEntitySectionManagerHistoryAccessor;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.area.PlannedWrite.Planned;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * The noted places and the area writes of one running server, for {@link rotp.core.api.history.AreaHistory}. Server
 * thread only.
 */
public final class AreaRuntime {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final LevelResource FOLDER = new LevelResource("data/jojo_ripples_areas");
	private static final int TICKET_TIMEOUT_TICKS = 100;
	private static final TicketType<ChunkPos> TICKET = TicketType.create("rotp_area_history",
			Comparator.comparingLong(ChunkPos::toLong), TICKET_TIMEOUT_TICKS);
	/** Whoever has a container of the place open stands at most this far from the place. */
	private static final double MENU_REACH_BLOCKS = 8.0;

	/** Whether a written chunk has not been saved since its write. Read by the save hook before anything else. */
	private static volatile boolean anyUnsaved;

	/** A write that can still be taken back. */
	private record Open(AreaChunks chunks, AreaWrite write, AreaRecords.Prepared prepared) {
		AreaHeader header() {
			return prepared.stored().header;
		}
	}

	private final HistoryRuntime runtime;
	private final AreaNotes notes;
	private final AreaRecords records;
	private boolean loaded;
	/** Not null until every write of earlier runs is known to be in the world. */
	@Nullable private AreaCompletion completion;
	/** The write of the present piece of safe-point work. */
	@Nullable private Open open;
	/** Written chunks that have not been saved since. */
	private final Map<ResourceKey<Level>, LongSet> unsaved = new HashMap<>();

	public AreaRuntime(HistoryRuntime runtime) {
		this.runtime = runtime;
		Path folder = runtime.server.getWorldPath(FOLDER);
		this.notes = new AreaNotes(runtime.server, folder.resolve("notes"));
		this.records = new AreaRecords(runtime.server, folder.resolve("writes"));
	}

	// ---- life

	/** The levels are up: reads what earlier runs left, and from the next tick on finishes what a crash interrupted. */
	public void start() {
		loaded = true;
		notes.load();
		records.load();
		completion = new AreaCompletion(runtime, this, records);
	}

	// an add-on may ask before the server's start event has reached this mod
	private void requireLoaded() {
		if (!loaded) {
			start();
		}
	}

	/** For a new server, and for one that has stopped. */
	public static void resetFlags() {
		anyUnsaved = false;
		NotedBeings.stopWatching();
	}

	/** At the end of each tick. */
	public void tick() {
		records.retryDeletes();
		if (completion != null && completion.tick()) {
			completion = null;
		}
	}

	/** A piece of safe-point work is over: the write it made stands from here on. */
	public void workDone() {
		Open done = open;
		if (done == null) {
			return;
		}
		open = null;
		records.add(done.prepared(), done.write().applySerial());
		stamp(done.chunks(), done.header().chunks(), done.header().number());
		done.write().keep();
	}

	/** A whole-world rewind was committed: a write it undid has not happened. */
	public void rewoundTo(WholeWorldSessionImpl session) {
		Predicate<AreaHeader> reached = header -> header.chunks().stream()
				.allMatch(chunk -> session.reaches(header.entry().dimension(), chunk));
		if (open != null && open.write().applySerial() > session.applySerialAtMark() && reached.test(open.header())) {
			records.discard(open.prepared());
			open = null;
		}
		records.dropAfter(session.applySerialAtMark(), reached);
	}

	// ---- saving

	public static boolean anyUnsaved() {
		return anyUnsaved;
	}

	/** These chunks hold the write with this number from now on. */
	void stamp(AreaChunks chunks, Collection<ChunkPos> written, long number) {
		LongSet waiting = unsaved.computeIfAbsent(chunks.level.dimension(), dimension -> new LongOpenHashSet());
		for (ChunkPos chunk : written) {
			AreaStamps.set(chunks.at(chunk), number);
			waiting.add(chunk.toLong());
		}
		anyUnsaved = true;
	}

	/**
	 * A chunk's blocks go to the disk. Its creatures are saved at other times and in another file; those of a written
	 * chunk have to go with it, for its stamp speaks for both after a crash.
	 */
	@SuppressWarnings("unchecked")
	public void chunkSaved(ServerLevel level, ChunkPos chunk) {
		LongSet waiting = unsaved.get(level.dimension());
		if (waiting == null || !waiting.remove(chunk.toLong())) {
			return;
		}
		if (waiting.isEmpty()) {
			unsaved.remove(level.dimension());
			anyUnsaved = !unsaved.isEmpty();
		}
		var entities = (PersistentEntitySectionManagerHistoryAccessor<Entity>) ((ServerLevelHistoryAccessor) level)
				.jojo_ripples$entityManager();
		if (!entities.jojo_ripples$storeChunkSections(chunk.toLong(), entity -> {})) {
			LOGGER.warn("The creatures of the written chunk {} in {} could not be saved with it", chunk,
					level.dimension().location());
		}
	}

	// ---- chunks

	/** What a plan looks at: the chunks of the place, those its edge touches, and those a write reached besides. */
	private static Set<ChunkPos> needed(AreaHeader header) {
		Set<ChunkPos> chunks = new LinkedHashSet<>(header.entry().shape().chunksWithEdge());
		chunks.addAll(header.chunks());
		return chunks;
	}

	/** Asks for chunks and keeps them for some seconds; null while one is not there with its creatures. */
	@Nullable
	AreaChunks request(ServerLevel level, Collection<ChunkPos> wanted) {
		for (ChunkPos chunk : wanted) {
			level.getChunkSource().addRegionTicket(TICKET, chunk, 0, chunk);
		}
		return AreaChunks.of(level, wanted);
	}

	public AreaRefusal fetch(UUID id) {
		requireLoaded();
		AreaHeader note = notes.header(id);
		AreaHeader header = note != null ? note : records.undoable(id);
		if (header == null) {
			return AreaRefusal.UNKNOWN_ID;
		}
		ServerLevel level = runtime.server.getLevel(header.entry().dimension());
		if (level == null) {
			return AreaRefusal.LEVEL_MISSING;
		}
		return request(level, needed(header)) != null ? AreaRefusal.NONE : AreaRefusal.NOT_LOADED;
	}

	// ---- notes

	public List<AreaEntry> notes() {
		requireLoaded();
		return notes.list();
	}

	public AreaRefusal note(ServerLevel level, AreaShape shape, AreaLabel label) {
		requireLoaded();
		if (isKnown(label.id())) {
			return AreaRefusal.ALREADY_WRITTEN;
		}
		// what an open write put there can still be taken back
		if (isWriting() || open != null) {
			return AreaRefusal.WRITE_IN_PROGRESS;
		}
		AreaChunks chunks = AreaChunks.of(level, shape.chunks());
		if (chunks == null) {
			return AreaRefusal.NOT_LOADED;
		}
		try {
			notes.add(label, shape, chunks);
			return AreaRefusal.NONE;
		}
		catch (IOException | RuntimeException exception) {
			LOGGER.error("The place around {} in {} could not be noted for {}", shape.centre(),
					level.dimension().location(), label.source(), exception);
			return AreaRefusal.FAILED;
		}
	}

	public boolean forgetNote(UUID id) {
		requireLoaded();
		return notes.forget(id);
	}

	public AreaPlan planNote(UUID id, AreaRules rules) {
		requireLoaded();
		return plan(id, notes::header, null, (header, chunks, forWrite) -> {
			NoteBody body = notes.body(header);
			return body != null ? body.plan(chunks, header.entry().shape(), header.entry().gameTime(),
					uuid -> NotedBeings.isGone(runtime.server, uuid), rules, forWrite) : null;
		});
	}

	// ---- writes

	public List<AreaEntry> writes() {
		requireLoaded();
		return records.undoable();
	}

	public boolean forgetWrite(UUID id) {
		requireLoaded();
		return records.forget(id);
	}

	public AreaPlan planUndo(UUID id, AreaRules rules) {
		requireLoaded();
		return plan(id, records::undoable, id, (header, chunks, forWrite) -> {
			AreaDelta written = records.body(id);
			return written != null ? RecordPlans.undo(chunks, written, header.entry().gameTime(),
					records.olderThan(header), rules, forWrite) : null;
		});
	}

	@FunctionalInterface
	private interface Planner {
		/** Null if the file of the note or write cannot be used. */
		@Nullable
		AreaChange plan(AreaHeader header, AreaChunks chunks, boolean forWrite);
	}

	private AreaPlan plan(UUID id, Function<UUID, AreaHeader> find, @Nullable UUID undoes, Planner planner) {
		AreaHeader header = find.apply(id);
		if (header == null) {
			return refused(AreaRefusal.UNKNOWN_ID);
		}
		return new PlannedWrite(this, header.entry(), undoes, forWrite -> {
			// it may have been forgotten or undone since the first look
			if (find.apply(id) == null) {
				return Planned.refused(AreaRefusal.UNKNOWN_ID);
			}
			if (isWriting()) {
				return Planned.refused(AreaRefusal.WRITE_IN_PROGRESS);
			}
			ServerLevel level = runtime.server.getLevel(header.entry().dimension());
			if (level == null) {
				return Planned.refused(AreaRefusal.LEVEL_MISSING);
			}
			AreaChunks chunks = AreaChunks.of(level, needed(header));
			if (chunks == null) {
				return Planned.refused(AreaRefusal.NOT_LOADED);
			}
			try {
				AreaChange change = planner.plan(header, chunks, forWrite);
				return change != null ? Planned.of(change) : Planned.refused(AreaRefusal.UNREADABLE);
			}
			catch (RuntimeException exception) {
				LOGGER.error("The plan of {} for the place of {} failed; nothing was changed", header.entry().label().source(),
						id, exception);
				return Planned.refused(AreaRefusal.FAILED);
			}
		});
	}

	/** A plan that never came to be. */
	public static AreaPlan refused(AreaRefusal refusal) {
		return new PlannedWrite.Refused(refusal);
	}

	private boolean isKnown(UUID id) {
		return notes.header(id) != null || records.knows(id) || open != null && open.header().id().equals(id);
	}

	private boolean isWriting() {
		return completion != null || runtime.applying();
	}

	private AreaRefusal refusalToWrite(UUID id) {
		if (HistoryRuntime.of(runtime.server) != runtime) {
			return runtime.server.isSameThread() ? AreaRefusal.SERVER_UNAVAILABLE : AreaRefusal.NOT_SERVER_THREAD;
		}
		if (isKnown(id)) {
			return AreaRefusal.ALREADY_WRITTEN;
		}
		if (!runtime.atSafePoint()) {
			return AreaRefusal.NOT_AT_SAFE_POINT;
		}
		// one at a time, or the first could no longer be taken back
		return isWriting() || open != null ? AreaRefusal.WRITE_IN_PROGRESS : AreaRefusal.NONE;
	}

	AreaWritten write(PlannedWrite plan, AreaLabel label) {
		AreaRefusal refusal = refusalToWrite(label.id());
		if (refusal != AreaRefusal.NONE) {
			return AreaWritten.refused(refusal);
		}
		ServerLevel level = runtime.server.getLevel(plan.dimension);
		if (level != null) {
			closeMenus(level, plan.shape);
		}
		Planned planned = plan.planner.plan(true);
		AreaChange change = planned.change();
		if (change == null) {
			return AreaWritten.refused(planned.refusal());
		}
		AreaRecords.Prepared prepared;
		AreaWrite write;
		try {
			prepared = records.prepare(label, plan.shape, change, plan.undoes);
			write = new AreaWrite(runtime, change, prepared.step());
		}
		catch (RuntimeException exception) {
			LOGGER.error("Area write {} of {} could not be prepared; nothing was changed", label.id(), label.source(),
					exception);
			return AreaWritten.refused(AreaRefusal.FAILED);
		}
		AreaRefusal result = write.apply();
		if (result != AreaRefusal.NONE) {
			return AreaWritten.refused(result);
		}
		open = new Open(change.chunks(), write, prepared);
		return new AreaWritten(AreaRefusal.NONE, change.counts());
	}

	/** What somebody is moving between a container of the place and themselves comes to rest first. */
	void closeMenus(ServerLevel level, AreaShape shape) {
		AABB reach = shape.bounds().inflate(MENU_REACH_BLOCKS);
		for (ServerPlayer player : List.copyOf(level.players())) {
			if (player.containerMenu != player.inventoryMenu && reach.contains(player.position())) {
				player.closeContainer();
			}
		}
	}

	public boolean takeBack(UUID id) {
		if (open == null || !open.header().id().equals(id)) {
			LOGGER.warn("Area write {} cannot be taken back: the present piece of safe-point work has not made it", id);
			return false;
		}
		AreaWrite write = open.write();
		if (!write.isLatest()) {
			LOGGER.warn("Area write {} cannot be taken back: a rewind came after it", id);
			return false;
		}
		open = null;
		return write.takeBack();
	}
}
