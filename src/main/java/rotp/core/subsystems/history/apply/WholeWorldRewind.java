package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.pending.ChunkPatch;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.world.LoadedChunks;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;

/**
 * One whole-world rewind: staged without touching the world, applied as one step with an inverse that takes back
 * whatever part of it ran, and made final by the commit.
 *
 * <p>Order of the apply: the participants; containers closed and Stands called back; blocks, block entities and
 * chunk attachments of the loaded chunks; entities; players; level data and world saved data. What is not in memory
 * (unloaded chunks, entities stored with them, offline players) is settled by the commit through the pending
 * store.</p>
 */
public final class WholeWorldRewind implements RewindTransaction {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** The region of rule G1's event: the whole level. */
	private static final AABB WHOLE_LEVEL = new AABB(-3.0E7, -4096.0, -3.0E7, 3.0E7, 4096.0, 3.0E7);

	private record ChunkWork(ServerLevel level, LevelChunk chunk, long pos, @Nullable ChunkPage page,
			@Nullable ChunkImage image) {}

	private record PatchWork(ServerLevel level, long pos, @Nullable ChunkPage page, @Nullable ChunkImage image) {}

	private record ChunkContents(@Nullable ChunkPage page, @Nullable ChunkImage image) {}

	private record PlayerStep(UUID uuid, EntityImage marked, EntityImage before) {}

	private record AttachmentUndo(LevelChunk chunk, @Nullable CompoundTag before, @Nullable CompoundTag after) {}

	private final HistoryRuntime runtime;
	private final WholeWorldSessionImpl session;
	private final RewindRequest request;
	private final HistoryRefusal refusal;
	private final int serial;

	private final List<ChunkWork> loaded = new ArrayList<>();
	private final List<PatchWork> later = new ArrayList<>();
	private EntityWork.Plan entities = new EntityWork.Plan();
	private final List<PlayerStep> players = new ArrayList<>();
	private final List<Map.Entry<UUID, EntityImage>> offline = new ArrayList<>();
	private int playersLeft;
	private WorldDataWork.Plan worldData = new WorldDataWork.Plan();
	private int stagedBlocks;
	private long stageNanos;

	private final List<BlockWork.Undo> blockUndo = new ArrayList<>();
	private final List<BlockWork.BlockEntityUndo> blockEntityUndo = new ArrayList<>();
	private final List<AttachmentUndo> attachmentUndo = new ArrayList<>();
	private final Map<ServerLevel, List<BlockPos>> restored = new IdentityHashMap<>();
	private final List<Runnable> participantInverses = new ArrayList<>();
	private final List<PlayerStep> playersReloaded = new ArrayList<>();
	private final List<UUID> playerStandsCalledBack = new ArrayList<>();
	private final int[] blockEntityCounts = new int[2];
	private int blocksRestored;
	private int chunkAttachmentsRestored;
	private long epoch;
	private long applyNanos;
	private boolean started;
	private boolean applied;
	private boolean rolledBack;
	private boolean committed;

	private WholeWorldRewind(HistoryRuntime runtime, WholeWorldSessionImpl session, RewindRequest request,
			HistoryRefusal refusal) {
		this.runtime = runtime;
		this.session = session;
		this.request = request;
		this.refusal = refusal;
		this.serial = runtime.safePointSerial();
	}

	public static RewindTransaction stage(HistoryRuntime runtime, WholeWorldSessionImpl session, RewindRequest request) {
		HistoryRefusal refusal = HistoryRefusal.NONE;
		if (!runtime.server.isSameThread()) {
			refusal = HistoryRefusal.NOT_SERVER_THREAD;
		}
		else if (session.state() == HistorySession.State.CLOSED) {
			refusal = HistoryRefusal.SESSION_CLOSED;
		}
		else if (session.state() == HistorySession.State.OPENING) {
			refusal = HistoryRefusal.SESSION_NOT_SAMPLED;
		}
		else if (!runtime.atSafePoint()) {
			refusal = HistoryRefusal.NOT_AT_SAFE_POINT;
		}
		else if (runtime.applying()) {
			refusal = HistoryRefusal.REWIND_IN_PROGRESS;
		}
		if (refusal != HistoryRefusal.NONE) {
			return new WholeWorldRewind(runtime, session, request, refusal);
		}
		long start = System.nanoTime();
		Map<UUID, Entity> live = EntityWork.liveEntities(runtime.server);
		RewindRequest effective = request.respectsTimeImmunities()
				? excludingImmuneEntities(runtime.server, session, request, live) : request;
		WholeWorldRewind rewind = new WholeWorldRewind(runtime, session, effective, refusal);
		rewind.plan(live);
		rewind.stageNanos = System.nanoTime() - start;
		return rewind;
	}

	// ---- stage

	private static RewindRequest excludingImmuneEntities(MinecraftServer server, WholeWorldSessionImpl session,
			RewindRequest request, Map<UUID, Entity> live) {
		Set<UUID> candidates = new HashSet<>(live.keySet());
		candidates.addAll(session.ledger.marked.keySet());
		candidates.addAll(session.ledger.created);
		candidates.addAll(session.players.keySet());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			candidates.add(player.getUUID());
		}
		Set<UUID> untouched = new HashSet<>(request.untouched());
		for (UUID uuid : candidates) {
			if (untouched.contains(uuid)) {
				continue;
			}
			Entity entity = live.get(uuid);
			if (entity == null) {
				entity = server.getPlayerList().getPlayer(uuid);
			}
			EntityImage marked = session.ledger.marked.get(uuid);
			if (marked == null) {
				marked = session.players.get(uuid);
			}
			if (isTimeImmune(session, server, uuid, entity, marked)) {
				untouched.add(uuid);
			}
		}
		return untouched.equals(request.untouched()) ? request : new RewindRequest(untouched, request.rewinder(), true);
	}

	private static boolean isTimeImmune(WholeWorldSessionImpl session, MinecraftServer server, UUID uuid,
			@Nullable Entity entity, @Nullable EntityImage marked) {
		ResourceKey<Level> current = null;
		if (entity != null && entity.level() instanceof ServerLevel level) {
			current = level.dimension();
			LevelImage image = session.levels.get(current);
			if (image != null && TimeImmunities.exemptFromRewind(entity, image.gameTime)) {
				return true;
			}
		}
		else {
			var lastPlace = session.ledger.lastPlace.get(uuid);
			if (lastPlace != null) {
				current = lastPlace.dimension();
				if (isTimeImmuneIn(session, server, uuid, current)) {
					return true;
				}
			}
		}
		return marked != null && !marked.dimension().equals(current)
				&& isTimeImmuneIn(session, server, uuid, marked.dimension());
	}

	private static boolean isTimeImmuneIn(WholeWorldSessionImpl session, MinecraftServer server, UUID uuid,
			ResourceKey<Level> dimension) {
		LevelImage image = session.levels.get(dimension);
		return image != null && TimeImmunities.exemptFromRewind(server.getLevel(dimension), uuid, image.gameTime);
	}

	private void plan(Map<UUID, Entity> live) {
		MinecraftServer server = runtime.server;
		Map<ResourceKey<Level>, HeldByTimeStop> held = new HashMap<>();
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = session.levels.get(level.dimension());
			if (image == null) {
				continue;
			}
			held.put(level.dimension(), HeldByTimeStop.of(level, image.gameTime, WHOLE_LEVEL));
			planChunks(level, image);
		}
		entities = EntityWork.stage(session, request, live, held, server.registryAccess());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID uuid = player.getUUID();
			EntityImage marked = session.players.get(uuid);
			HeldByTimeStop ofLevel = held.get(player.level().dimension());
			if (marked == null || request.untouched().contains(uuid) || (ofLevel != null && ofLevel.holds(player))) {
				playersLeft++;
				continue;
			}
			CompoundTag saved = EntityImages.savePlayer(player);
			EntityImage before = EntityImages.image(player, saved);
			// a Stand that is out is no saved data: a player is as at the mark only if his Stand is out or away as then
			CompoundTag comparable = AttachmentHistory.playerSnapshot(saved);
			EntityImage current = comparable == saved ? before : EntityImages.image(player, comparable);
			if (EntityImages.same(marked, current, comparable) && StandLinks.isOut(player) == session.standsOut.contains(uuid)) {
				playersLeft++;
				continue;
			}
			players.add(new PlayerStep(uuid, marked, before));
		}
		for (Map.Entry<UUID, EntityImage> entry : session.players.entrySet()) {
			if (server.getPlayerList().getPlayer(entry.getKey()) == null && !request.untouched().contains(entry.getKey())) {
				offline.add(Map.entry(entry.getKey(), entry.getValue()));
			}
		}
		worldData = WorldDataWork.stage(session, server);
	}

	// A chunk the session's range does not reach is not planned: it keeps what it holds, and its page and its sample
	// stay with the session, so that it still goes back to the mark once it is reached.
	private void planChunks(ServerLevel level, LevelImage image) {
		LongOpenHashSet planned = new LongOpenHashSet();
		Long2ObjectOpenHashMap<ChunkPage> pages = session.pages().get(level.dimension());
		if (pages != null) {
			for (Long2ObjectMap.Entry<ChunkPage> entry : pages.long2ObjectEntrySet()) {
				long pos = entry.getLongKey();
				ChunkPage page = entry.getValue();
				if (page.isEmpty() || !session.reaches(level.dimension(), pos)) {
					continue;
				}
				planned.add(pos);
				planChunk(level, image, pos, page, LoadedChunks.find(level, pos));
			}
		}
		// unloaded with other block entities or attachments than at the mark
		for (long pos : image.unloadedChanged) {
			if (session.reaches(level.dimension(), pos) && planned.add(pos) && LoadedChunks.find(level, pos) == null) {
				planChunk(level, image, pos, null, null);
			}
		}
		// loaded: a block entity or an attachment can differ without any block having changed
		for (long pos : image.seen) {
			if (planned.contains(pos) || !session.reaches(level.dimension(), pos)) {
				continue;
			}
			ChunkImage marked = image.chunks.get(pos);
			LevelChunk chunk = LoadedChunks.find(level, pos);
			if (chunk != null && (marked != null || chunk.hasAttachments())) {
				planChunk(level, image, pos, null, chunk);
			}
		}
	}

	private void planChunk(ServerLevel level, LevelImage image, long pos, @Nullable ChunkPage page,
			@Nullable LevelChunk chunk) {
		ChunkImage marked = image.chunks.get(pos);
		if (request.respectsTimeImmunities()) {
			ChunkContents contents = excludingImmuneBlocks(level, image.gameTime, new ChunkPos(pos), page, marked);
			page = contents.page();
			marked = contents.image();
		}
		if (chunk == null) {
			later.add(new PatchWork(level, pos, page, marked));
		}
		else {
			loaded.add(new ChunkWork(level, chunk, pos, page, marked));
			stagedBlocks += page != null ? page.size() : 0;
		}
	}

	// Use the same decision for a position's block and saved data. This also filters patches before they can be
	// committed to disk and ensures the inverse sees only positions the rewind actually wrote.
	private static ChunkContents excludingImmuneBlocks(ServerLevel level, long rewindPoint, ChunkPos chunk,
			@Nullable ChunkPage page, @Nullable ChunkImage marked) {
		int minY = level.getMinBuildHeight();
		ChunkPage blocks = page;
		if (page != null) {
			for (var record : page.entries()) {
				int packed = record.getIntKey();
				BlockPos pos = ChunkPage.unpack(packed, chunk, minY);
				if (TimeImmunities.exemptFromRewind(level, pos, rewindPoint)) {
					if (blocks == page) {
						blocks = new ChunkPage();
						for (var original : page.entries()) {
							blocks.put(original.getIntKey(), original.getValue());
						}
					}
					blocks.remove(packed);
				}
			}
		}
		ChunkImage data = marked;
		if (marked != null) {
			for (long packed : marked.blockEntities.keySet()) {
				BlockPos pos = BlockPos.of(packed);
				int local = ChunkPage.pack(pos, minY);
				boolean exempt = page != null && page.contains(local) ? blocks == null || !blocks.contains(local)
						: TimeImmunities.exemptFromRewind(level, pos, rewindPoint);
				if (exempt) {
					if (data == marked) {
						data = new ChunkImage();
						data.attachments = marked.attachments;
						data.blockEntities.putAll(marked.blockEntities);
					}
					data.blockEntities.remove(packed);
				}
			}
		}
		return new ChunkContents(blocks != null && !blocks.isEmpty() ? blocks : null, data);
	}

	// ---- the transaction

	@Override
	public boolean ready() {
		return refusal == HistoryRefusal.NONE;
	}

	@Override
	public HistoryRefusal refusal() {
		return refusal;
	}

	@Override
	public AtomicRollbackJournal.Entry asJournalEntry(String id) {
		return AtomicRollbackJournal.entry(id, this::apply, this::rollback);
	}

	@Override
	public boolean run() {
		if (!ready()) {
			return false;
		}
		AtomicRollbackJournal.Outcome outcome =
				AtomicRollbackJournal.apply(List.of(asJournalEntry("world_history.rewind")));
		if (!outcome.applied()) {
			LOGGER.error("World history: the rewind of session {} of {} failed and was taken back ({})", session.id(),
					session.source(), outcome.status(), outcome.failure());
			return false;
		}
		commit();
		return true;
	}

	@Override
	public boolean applied() {
		return applied;
	}

	@Override
	public boolean committed() {
		return committed;
	}

	@Override
	public RewindSummary summary() {
		return new RewindSummary(
				applied ? blocksRestored : stagedBlocks,
				later.size(),
				blockEntityCounts[0],
				blockEntityCounts[1],
				chunkAttachmentsRestored,
				entities.removed,
				entities.reloaded,
				entities.returned,
				entities.unchanged,
				entities.left,
				applied ? playersReloaded.size() : players.size(),
				offline.size(),
				worldData.restored,
				worldData.skipped,
				stageNanos,
				applyNanos);
	}

	// ---- apply

	private void apply() {
		if (refusal != HistoryRefusal.NONE) {
			throw new IllegalStateException("The rewind was refused: " + refusal);
		}
		if (started) {
			throw new IllegalStateException("A rewind applies once");
		}
		if (!runtime.atSafePoint() || runtime.safePointSerial() != serial || runtime.applying()
				|| session.state() != HistorySession.State.OPEN) {
			throw new IllegalStateException("The staged rewind is stale: apply it in the safe point that staged it");
		}
		long start = System.nanoTime();
		MinecraftServer server = runtime.server;
		started = true;
		NeoForge.EVENT_BUS.post(new WorldRewindEvent.Pre(server, session, request));
		runtime.beginApply();
		session.rewinding = true;
		try {
			epoch = PendingStore.global(server).nextEpoch();
			for (HistoryParticipant participant : HistoryParticipants.all()) {
				Runnable inverse = participant.restore(server, session, session.participantData.get(participant.id()),
						request);
				if (inverse != null) {
					participantInverses.add(inverse);
				}
			}
			for (PlayerStep step : players) {
				ServerPlayer player = server.getPlayerList().getPlayer(step.uuid());
				if (player != null) {
					player.closeContainer();
					if (StandLinks.callBack(player)) {
						playerStandsCalledBack.add(step.uuid());
					}
				}
			}
			applyChunks();
			EntityWork.apply(runtime, entities, epoch);
			for (PlayerStep step : players) {
				ServerPlayer player = server.getPlayerList().getPlayer(step.uuid());
				if (player != null) {
					playersReloaded.add(step);
					mount(PlayerWork.reload(runtime, player, step.marked(), session, request), step.marked());
				}
			}
			WorldDataWork.apply(worldData);
			applied = true;
		}
		finally {
			session.rewinding = false;
			runtime.endApply();
			applyNanos = System.nanoTime() - start;
		}
	}

	private void applyChunks() {
		for (ChunkWork work : loaded) {
			if (work.page() != null) {
				blocksRestored += BlockWork.restore(work.level(), work.chunk(), work.page(), session, blockUndo,
						restored.computeIfAbsent(work.level(), level -> new ArrayList<>()), true);
			}
		}
		for (ChunkWork work : loaded) {
			if (work.image() != null) {
				BlockWork.restoreBlockEntities(work.level(), work.chunk(), work.image(), blockEntityUndo,
						blockEntityCounts);
			}
			HolderLookup.Provider registries = work.level().registryAccess();
			CompoundTag now = Sampler.chunkAttachments(work.chunk(), registries);
			CompoundTag marked = work.image() != null && work.image().attachments != null
					? work.image().attachments.decode() : null;
			if (now == null ? marked != null : !now.equals(marked)) {
				attachmentUndo.add(new AttachmentUndo(work.chunk(), now, marked));
				restoreAttachments(work.chunk(), now, marked, registries);
				chunkAttachmentsRestored++;
			}
		}
	}

	private static void restoreAttachments(LevelChunk chunk, @Nullable CompoundTag now, @Nullable CompoundTag target,
			HolderLookup.Provider registries) {
		AttachmentRestore.restore(chunk, now, target, saved -> chunk.readAttachmentsFromNBT(registries, saved),
				Sampler.PATCH_STAMP_ID::equals);
		chunk.setUnsaved(true);
	}

	private void mount(ServerPlayer player, EntityImage image) {
		if (image.vehicle() == null || !player.level().dimension().equals(image.dimension())) {
			return;
		}
		Entity vehicle = player.serverLevel().getEntity(image.vehicle());
		if (vehicle != null && vehicle != player && !vehicle.isRemoved()) {
			player.startRiding(vehicle, true);
		}
	}

	// ---- inverse

	private void rollback() {
		if (!started || committed || rolledBack) {
			return;
		}
		rolledBack = true;
		applied = false;
		MinecraftServer server = runtime.server;
		List<RuntimeException> failures = new ArrayList<>();
		runtime.beginApply();
		session.rewinding = true;
		try {
			attempt(failures, () -> WorldDataWork.undo(worldData));
			for (int index = playersReloaded.size() - 1; index >= 0; index--) {
				PlayerStep step = playersReloaded.get(index);
				attempt(failures, () -> {
					ServerPlayer player = server.getPlayerList().getPlayer(step.uuid());
					if (player != null) {
						mount(PlayerWork.reload(runtime, player, step.before(), null, null), step.before());
					}
				});
			}
			playersReloaded.clear();
			attempt(failures, () -> EntityWork.undo(runtime, entities));
			attempt(failures, () -> {
				for (int index = attachmentUndo.size() - 1; index >= 0; index--) {
					AttachmentUndo step = attachmentUndo.get(index);
					restoreAttachments(step.chunk(), step.after(), step.before(),
							step.chunk().getLevel().registryAccess());
				}
				attachmentUndo.clear();
			});
			attempt(failures, () -> BlockWork.undoBlockEntities(blockEntityUndo));
			attempt(failures, () -> BlockWork.undo(blockUndo, session));
		}
		finally {
			session.rewinding = false;
			runtime.endApply();
		}
		List<UUID> stands = new ArrayList<>(playerStandsCalledBack);
		stands.addAll(entities.standsCalledBack);
		for (UUID uuid : stands) {
			attempt(failures, () -> callOut(uuid));
		}
		for (int index = participantInverses.size() - 1; index >= 0; index--) {
			attempt(failures, participantInverses.get(index));
		}
		participantInverses.clear();
		restored.clear();
		if (!failures.isEmpty()) {
			RuntimeException first = failures.get(0);
			for (int index = 1; index < failures.size(); index++) {
				first.addSuppressed(failures.get(index));
			}
			throw first;
		}
	}

	private static void attempt(List<RuntimeException> failures, Runnable step) {
		try {
			step.run();
		}
		catch (RuntimeException exception) {
			failures.add(exception);
		}
	}

	private void callOut(UUID uuid) {
		LivingEntity user = living(uuid);
		if (user != null) {
			StandLinks.callOut(user);
		}
	}

	@Nullable
	private LivingEntity living(UUID uuid) {
		MinecraftServer server = runtime.server;
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player != null) {
			return player;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(uuid) instanceof LivingEntity living) {
				return living;
			}
		}
		return null;
	}

	// ---- commit

	@Override
	public void commit() {
		if (!applied || committed || rolledBack) {
			return;
		}
		committed = true;
		MinecraftServer server = runtime.server;
		PendingStore global = PendingStore.global(server);
		for (PatchWork work : later) {
			PendingStore store = PendingStore.of(work.level());
			store.putPatch(work.pos(), ChunkPatch.of(store.nextSequence(), session.id(),
					work.level().getMinBuildHeight(), work.page(), work.image()));
			if (!request.respectsTimeImmunities()) {
				session.dropPage(work.level().dimension(), work.pos());
			}
			else if (work.page() != null) {
				session.settlePage(work.level().dimension(), work.pos(), work.page());
			}
			LevelImage image = session.levels.get(work.level().dimension());
			if (image != null && (!request.respectsTimeImmunities() || work.image() == image.chunks.get(work.pos()))) {
				image.unloadedChanged.remove(work.pos());
			}
		}
		for (UUID uuid : entities.tombstones) {
			global.addTombstone(uuid, epoch);
		}
		for (Map.Entry<UUID, EntityImage> player : offline) {
			global.putPlayer(player.getKey(), player.getValue());
		}
		// The positions and entities this rewind put back start again from the mark.
		for (ChunkWork work : loaded) {
			if (work.page() != null) {
				session.settlePage(work.level().dimension(), work.pos(), work.page());
			}
		}
		BlockJournal.changed();
		session.settleLedger(entities.settled);
		blockUndo.clear();
		blockEntityUndo.clear();
		attachmentUndo.clear();
		participantInverses.clear();
		runtime.rewoundTo(session);
		runtime.closeMarksAfter(session);

		// the rewind stands from here on: what follows may fail without taking it back
		for (Map.Entry<ServerLevel, List<BlockPos>> written : restored.entrySet()) {
			safely("waking the restored blocks", () -> BlockWork.wake(written.getKey(), written.getValue()));
		}
		restored.clear();
		for (PlayerStep step : playersReloaded) {
			if (session.standsOut.contains(step.uuid())) {
				safely("calling a Stand out again", () -> callOut(step.uuid()));
			}
		}
		for (Entity created : entities.created) {
			if (created instanceof LivingEntity living && session.standsOut.contains(created.getUUID())) {
				safely("calling a Stand out again", () -> StandLinks.callOut(living));
			}
		}
		// The records of who holds which Stand (the taken count and the uniqueness rules' registry) went back with the
		// world's saved data, or stayed where a server leaves that data alone. Either way they must say what each
		// player's data says now: a player the rewind left alone holds what he holds, and one who is offline gets the
		// mark's data with the world's next save.
		safely("recording the players' Stands", () -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				StandPower power = StandPower.get(player);
				StandUtil.trackTakenStand(player, power != null ? power.getPowerType() : null);
				StandUniqueness.sync(player);
			}
			for (Map.Entry<UUID, EntityImage> player : offline) {
				StandUniqueness.syncOffline(server, player.getKey(), player.getValue().data().decode());
			}
		});
		if (worldData.changesTime()) {
			safely("sending the time", server::forceTimeSynchronization);
		}
		LivingEntity rewinder = request.rewinder() != null ? living(request.rewinder()) : null;
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = session.levels.get(level.dimension());
			if (image != null) {
				safely("ending the time abilities begun after the mark",
						() -> RewindAppliedEvent.post(rewinder, level, image.gameTime, WHOLE_LEVEL, session.source(),
								request.untouched()));
			}
		}
		for (Entity created : entities.created) {
			safely("holding a restored entity in stopped time", () -> TimeStopState.repinOrReleaseOnServer(created));
		}
		for (PlayerStep step : playersReloaded) {
			ServerPlayer player = server.getPlayerList().getPlayer(step.uuid());
			if (player != null) {
				safely("holding a restored player in stopped time", () -> TimeStopState.repinOrReleaseOnServer(player));
			}
		}
		RewindSummary summary = summary();
		safely("telling the listeners", () -> NeoForge.EVENT_BUS.post(new WorldRewindEvent.Post(server, session, request,
				summary)));
		LOGGER.debug("World history: session {} of {} rewound the world to game time {}: {}", session.id(),
				session.source(), session.markGameTime(), summary);
	}

	private static void safely(String what, Runnable step) {
		try {
			step.run();
		}
		catch (RuntimeException exception) {
			LOGGER.error("World history: after a rewind, {} failed", what, exception);
		}
	}
}
