package rotp.core.subsystems.history.area;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHold;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.mixin.history.PersistentEntitySectionManagerHistoryAccessor;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.OpenMenus;
import rotp.core.subsystems.history.area.PlannedWrite.Planned;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * The noted places, the recent past of places and the area writes of one running server, for
 * {@link rotp.core.api.history.AreaHistory}. Server thread only.
 */
public final class AreaRuntime {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final LevelResource FOLDER = new LevelResource("data/jojo_ripples_areas");
	private static final int TICKET_TIMEOUT_TICKS = 100;
	private static final TicketType<ChunkPos> TICKET = TicketType.create("rotp_area_history",
			Comparator.comparingLong(ChunkPos::toLong), TICKET_TIMEOUT_TICKS);
	/** Whether a written chunk has not been saved since its write. Read by the save hook before anything else. */
	private static volatile boolean anyUnsaved;

	/**
	 * A write that can still be taken back.
	 *
	 * @param point the game time of the moment its containers were filled from; empty for an undo, which fills none
	 */
	private record Open(AreaChange change, AreaWrite write, AreaRecords.Prepared prepared, OptionalLong point) {
		AreaHeader header() {
			return prepared.stored().header;
		}
	}

	private final HistoryRuntime runtime;
	private final AreaNotes notes;
	private final AreaRecords records;
	private final Trail trail;
	final HeldWrites held;
	private final WritesAgain again;
	private final BrokenOut brokenOut;
	private boolean loaded;
	/** Not null until every write of earlier runs is known to be in the world. */
	@Nullable private AreaCompletion completion;
	/** The write of the present piece of safe-point work. */
	@Nullable private Open open;
	/** What joins a level now is put there by the history: for a later rewind it began then, whatever it had been before. */
	private boolean ownWork;
	/** Written chunks that have not been saved since. */
	private final Map<ResourceKey<Level>, LongSet> unsaved = new HashMap<>();
	/** Who logged in and may be in a block that was written while they were away; see {@link #playerLoggedIn}. */
	private final Set<UUID> arrivals = new LinkedHashSet<>();

	public AreaRuntime(HistoryRuntime runtime) {
		this.runtime = runtime;
		Path folder = runtime.server.getWorldPath(FOLDER);
		this.notes = new AreaNotes(runtime.server, folder.resolve("notes"));
		this.records = new AreaRecords(runtime.server, folder.resolve("writes"));
		this.trail = new Trail(runtime.server);
		this.held = new HeldWrites(runtime.server, records);
		this.again = new WritesAgain(runtime, this, records);
		this.brokenOut = new BrokenOut(runtime, records, held, trail);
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
		Trail.remembering = false;
		NotedBeings.stopWatching();
	}

	/** @param strict whether a copy that nobody has let go of is an error and not only logged */
	public void stop(boolean strict) {
		trail.stop(strict);
	}

	/** At the end of each tick. */
	public void tick() {
		records.retryDeletes();
		if (completion != null && completion.tick()) {
			completion = null;
		}
		again.tick();
		if (!arrivals.isEmpty()) {
			arrivals.removeIf(this::hasRoom);
		}
	}

	/** The server has stopped and saved the world for the last time. */
	public void stopped() {
		again.stopped();
		records.retryDeletes();
		records.worldSaved((dimension, chunk) -> {
			LongSet waiting = unsaved.get(dimension);
			return waiting != null && waiting.contains(chunk.toLong());
		});
	}

	/**
	 * A write moves everybody out of the blocks it puts, but who was away then would log in inside them, and the game
	 * leaves them there to suffocate.
	 */
	public void playerLoggedIn(ServerPlayer player) {
		if (records.any()) {
			arrivals.add(player.getUUID());
		}
	}

	/** Whether nothing is left to do for somebody who logged in: they stand free now, or have left again. */
	private boolean hasRoom(UUID id) {
		ServerPlayer player = runtime.server.getPlayerList().getPlayer(id);
		if (player == null || player.isSpectator() || !records.covers(player.level().dimension(), player.blockPosition())) {
			return true;
		}
		if (!player.serverLevel().isPositionEntityTicking(player.blockPosition())) {
			return false;
		}
		try {
			AreaRoom.free(player.serverLevel(), player.getRootVehicle());
		}
		catch (RuntimeException exception) {
			LOGGER.error("{} may be inside a block of an area write and could not be moved out of it",
					player.getScoreboardName(), exception);
		}
		return true;
	}

	/** A piece of safe-point work is over: the write it made stands from here on. */
	public void workDone() {
		Open done = open;
		if (done == null) {
			return;
		}
		open = null;
		stand(done.change(), done.write(), done.prepared());
		again.remember(done.prepared().stored(), done.change());
		done.point().ifPresent(point -> {
			LongSet places = new LongOpenHashSet(done.change().delta().dataBefore().keySet());
			places.addAll(done.change().delta().dataAfter().keySet());
			runtime.items.written(done.change().chunks().level, places, point);
		});
	}

	/** A write that was applied stands from here on: it is listed, and everybody hears of it. */
	void stand(AreaChange change, AreaWrite write, AreaRecords.Prepared prepared) {
		AreaHeader header = prepared.stored().header;
		AreaEntry entry = header.entry();
		records.add(prepared, write.applySerial());
		records.noteRefilled(prepared, change.chunks());
		stamp(change.chunks(), header.chunks(), header.number());
		trail.written(entry.dimension(), header.chunks());
		AreaChange.Rewind rewind = change.rewind();
		if (rewind != null && !rewind.isAgain()) {
			trail.comings().wentBack(trail.tickInProgress(), entry.dimension(), rewind.tick(), entry.shape(),
					rewind.players().stream().map(AreaChange.PlayerChange::uuid).collect(Collectors.toSet()));
		}
		ownWork = true;
		try {
			write.keep(entry);
		}
		finally {
			ownWork = false;
		}
	}

	/** A whole-world rewind was committed: a write it undid has not happened, unless its ability has it {@link #hold held}. */
	public void rewoundTo(WholeWorldSessionImpl session) {
		forgetRecentPast();
		int mark = session.applySerialAtMark();
		Predicate<AreaHeader> reached = header -> header.chunks().stream()
				.allMatch(chunk -> session.reaches(header.entry().dimension(), chunk));
		if (open != null && open.write().applySerial() > mark && reached.test(open.header())) {
			if (HeldWrites.hasRule(open.header().entry())) {
				records.add(open.prepared(), open.write().applySerial());
			}
			else {
				records.discard(open.prepared());
			}
			open = null;
		}
		for (AreaRecords.Stored write : records.madeAfter(mark)) {
			if (!HeldWrites.hasRule(write.header.entry()) && reached.test(write.header)) {
				records.drop(write);
			}
		}
	}

	/**
	 * A whole-world rewind is over, everything is as at its mark and everybody was told: here what is held over it is
	 * written once more.
	 */
	public void worldRewound(WholeWorldSessionImpl session, RewindRequest request, Rewinder rewinder) {
		again.worldRewound(session, request, rewinder);
	}

	/** Somebody has taken a place or single beings back, by an ability with a history of its own or with ours. */
	public void rewoundElsewhere(RewindAppliedEvent event) {
		List<AreaRecords.Stored> stood = held.rewoundElsewhere(event, ownWork);
		// an area write leaves what was mined with whoever has it
		if (!ownWork && !stood.isEmpty()) {
			runtime.runAtSafePoint(() -> brokenOut.putBack(event.getLevel(), event.getRewindPoint(), event.getRegion(), stood));
		}
	}

	public static void hold(ResourceLocation source, AreaHold rule) {
		HeldWrites.register(source, rule);
	}

	// ---- the recent past

	public static void remember(ResourceLocation source, AreaMemory.Need need) {
		Trail.register(source, need);
	}

	/** Whether the recent past of any place is kept. Read by the hooks before anything else. */
	public static boolean remembering() {
		return Trail.remembering;
	}

	/** The trail of the server this level belongs to; null if it remembers nothing, or if this is not its thread. */
	@Nullable
	private static Trail trailOf(@Nullable Level level) {
		if (!Trail.remembering || !(level instanceof ServerLevel own)) {
			return null;
		}
		HistoryRuntime current = HistoryRuntime.current();
		return current != null && current.server == own.getServer() && current.server.isSameThread() ? current.areas.trail : null;
	}

	/** What the block at this position holds may have changed. */
	public static void contentsChanged(Level level, BlockPos pos) {
		Trail trail = trailOf(level);
		if (trail != null) {
			trail.contentsChanged(level.dimension(), pos);
		}
	}

	/**
	 * A bee is in a hive from now on.
	 *
	 * @param level null for a hive that stands in none yet
	 * @param data  what the hive keeps of the bee
	 */
	public static void wentIntoHive(@Nullable Level level, BlockPos hive, Entity bee, CustomData data) {
		Trail trail = trailOf(level);
		if (trail != null) {
			trail.wentIntoHive(level.dimension(), hive, bee, data);
		}
	}

	/** A bee has come out of a hive, as an entity with a new id. */
	public static void cameOutOfHive(Level level, BlockPos hive, Entity bee, CustomData data) {
		Trail trail = trailOf(level);
		if (trail != null) {
			trail.cameOutOfHive(level.dimension(), hive, bee, data);
		}
	}

	public void entityJoined(Entity entity, boolean fromDisk) {
		trail.entityJoined(entity, fromDisk, runtime.applying() || ownWork);
	}

	/** Has somebody put back into a level by an ability with a history of its own. */
	public boolean putBack(BooleanSupplier joins) {
		boolean before = ownWork;
		ownWork = true;
		try {
			return joins.getAsBoolean();
		}
		finally {
			ownWork = before;
		}
	}

	public void entityLeft(Entity entity) {
		trail.entityLeft(entity);
	}

	/** These items are about to fall from somebody who dies, or out of a player's hands. */
	public void dropped(Entity from, Collection<ItemEntity> items) {
		trail.dropped(from, items);
	}

	/** A creature or thing was turned into another one, which has an id of its own. */
	public void turnedInto(Entity from, Entity into) {
		if (NotedBeings.any()) {
			NotedBeings.turned(runtime.server, from.getUUID(), into.getUUID());
		}
		if (remembering()) {
			trail.turned(from, into);
		}
	}

	/** See {@link HistoryRuntime#goesOnAs}. */
	public void turnedBack(UUID former, Entity into) {
		if (former.equals(into.getUUID())) {
			return;
		}
		if (NotedBeings.any()) {
			NotedBeings.turned(runtime.server, former, into.getUUID());
		}
		if (remembering()) {
			trail.turnedBack(former, into);
		}
	}

	/**
	 * A player made something out of what they had, or traded.
	 *
	 * @param got   the new stacks, and what was left of the old ones; none of them empty
	 * @param given the stacks that are used up; none of them empty
	 */
	public void exchanged(ServerPlayer player, List<ItemStack> got, List<ItemStack> given) {
		trail.exchanged(player, got, given);
	}

	/**
	 * A player has set a block with their own hands.
	 *
	 * @param parts where it stands; first that part which carries its item
	 * @param used  one of the item it was made of
	 */
	public void placed(ServerPlayer player, List<BlockPos> parts, ItemStack used) {
		trail.placed(player, parts, used);
	}

	/** Everything else that belongs to this tick has happened. */
	public void tickOver() {
		trail.tickOver();
	}

	/** The world passed a point nobody may go back over. */
	public void forgetRecentPast() {
		trail.forget();
	}

	public int rememberedTicks(ServerLevel level, AreaShape shape) {
		long first = trail.firstMoment(level, shape);
		return first < 0L ? 0 : Math.toIntExact(trail.tickInProgress() - first);
	}

	public AreaPlan planMoment(ServerLevel level, AreaShape shape, int ticksAgo, AreaRules rules) {
		requireLoaded();
		long now = trail.tickInProgress();
		long tick = trail.lastMoment(level, shape, now - ticksAgo);
		if (tick < 0L) {
			return refused(trail.isTooMuch(level, shape) ? AreaRefusal.TOO_MUCH_THERE : AreaRefusal.NOT_REMEMBERED);
		}
		ResourceKey<Level> dimension = level.dimension();
		return new PlannedWrite(this, dimension, shape, null, OptionalLong.empty(), Math.toIntExact(now - tick), (without, forWrite) ->
				plan(dimension, shape, shape.chunksWithEdge(), chunks -> {
					List<Trail.Past> past = trail.at(chunks.level, shape, tick);
					return past == null ? Planned.refused(AreaRefusal.NOT_REMEMBERED)
							: Planned.of(TrailPlan.make(chunks, shape, past, trail, rules, without, forWrite));
				}));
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
	static Set<ChunkPos> needed(AreaHeader header) {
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
		return plan(id, notes::header, null, (header, chunks, without, forWrite) -> {
			NoteBody body = notes.body(header);
			return body != null ? body.plan(chunks, header.entry().shape(), header.entry().gameTime(),
					uuid -> NotedBeings.isGone(runtime.server, uuid), rules, without, forWrite) : null;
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
		return plan(id, records::undoable, id, (header, chunks, without, forWrite) -> {
			AreaDelta written = records.body(id);
			return written != null ? RecordPlans.undo(chunks, written, header, records.olderThan(header),
					records.keepsBlocks(id), rules, without, forWrite) : null;
		});
	}

	@FunctionalInterface
	private interface Planner {
		/** Null if the file of the note or write cannot be used. */
		@Nullable
		AreaChange plan(AreaHeader header, AreaChunks chunks, NotTaken without, boolean forWrite);
	}

	private AreaPlan plan(UUID id, Function<UUID, AreaHeader> find, @Nullable UUID undoes, Planner planner) {
		AreaHeader header = find.apply(id);
		if (header == null) {
			return refused(AreaRefusal.UNKNOWN_ID);
		}
		AreaEntry place = header.entry();
		OptionalLong notedAt = undoes == null ? OptionalLong.of(place.gameTime()) : OptionalLong.empty();
		return new PlannedWrite(this, place.dimension(), place.shape(), undoes, notedAt, 0, (without, forWrite) -> {
			// it may have been forgotten or undone since the first look
			if (find.apply(id) == null) {
				return Planned.refused(AreaRefusal.UNKNOWN_ID);
			}
			return plan(place.dimension(), place.shape(), needed(header), chunks -> {
				AreaChange change = planner.plan(header, chunks, without, forWrite);
				return change != null ? Planned.of(change) : Planned.refused(AreaRefusal.UNREADABLE);
			});
		});
	}

	private Planned plan(ResourceKey<Level> dimension, AreaShape shape, Collection<ChunkPos> wanted,
			Function<AreaChunks, Planned> planner) {
		if (isWriting()) {
			return Planned.refused(AreaRefusal.WRITE_IN_PROGRESS);
		}
		ServerLevel level = runtime.server.getLevel(dimension);
		if (level == null) {
			return Planned.refused(AreaRefusal.LEVEL_MISSING);
		}
		AreaChunks chunks = AreaChunks.of(level, wanted);
		if (chunks == null) {
			return Planned.refused(AreaRefusal.NOT_LOADED);
		}
		try {
			return planner.apply(chunks);
		}
		catch (RuntimeException exception) {
			LOGGER.error("A plan for the place around {} in {} failed; nothing was changed", shape.centre(),
					dimension.location(), exception);
			return Planned.refused(AreaRefusal.FAILED);
		}
	}

	/** A plan that never came to be. */
	public static AreaPlan refused(AreaRefusal refusal) {
		return new PlannedWrite.Refused(refusal);
	}

	private boolean isKnown(UUID id) {
		return notes.header(id) != null || records.knows(id) || again.knows(id)
				|| open != null && open.header().id().equals(id);
	}

	private boolean isWriting() {
		return completion != null || again.isWaiting() || runtime.applying();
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
		List<ServerPlayer> busy = level != null ? playersInMenus(level, plan.shape) : List.of();
		if (!busy.isEmpty()) {
			// nobody is thrown out of a menu for a write that does not happen
			AreaRefusal now = plan.planner.look().refusal();
			if (now != AreaRefusal.NONE) {
				return AreaWritten.refused(now);
			}
			busy.forEach(OpenMenus::close);
		}
		NotTaken without = new NotTaken();
		while (true) {
			Planned planned = plan.planner.plan(without, true);
			AreaChange change = planned.change();
			if (change == null) {
				// after a try, nothing is left to do but what was refused
				return AreaWritten.refused(without.isEmpty() ? planned.refusal() : AreaRefusal.FAILED);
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
			if (change.rewind() != null) {
				trail.comings().letOut(change.rewind().letOut());
			}
			AreaRefusal result = write.apply();
			if (result == AreaRefusal.NONE) {
				open = new Open(change, write, prepared,
						change.rewind() != null ? OptionalLong.of(change.rewind().gameTime()) : plan.notedAt);
				return new AreaWritten(AreaRefusal.NONE, change.counts());
			}
			if (result != AreaRefusal.FAILED || !without.add(write)) {
				return AreaWritten.refused(result);
			}
		}
	}

	private static List<ServerPlayer> playersInMenus(ServerLevel level, AreaShape shape) {
		AABB reach = shape.bounds().inflate(OpenMenus.REACH_BLOCKS);
		return level.players().stream()
				.filter(player -> player.containerMenu != player.inventoryMenu && reach.contains(player.position())).toList();
	}

	/** What somebody is moving between a container of the place and themselves comes to rest first. */
	void closeMenus(ServerLevel level, AreaShape shape) {
		playersInMenus(level, shape).forEach(OpenMenus::close);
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
