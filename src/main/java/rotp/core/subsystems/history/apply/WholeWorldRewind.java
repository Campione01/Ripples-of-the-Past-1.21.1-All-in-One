package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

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
import rotp.core.api.history.ReturnForm;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.StandHands;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.subsystems.fate.FateRuntime;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.pending.ChunkPatch;
import rotp.core.subsystems.history.area.SingleStacks;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.pending.PendingWork;
import rotp.core.subsystems.history.session.EntityLedger;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.world.LoadedChunks;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

/**
 * One whole-world rewind: staged without touching the world, applied as one step with an inverse that takes back
 * whatever part of it ran, and made final by the commit.
 *
 * <p>Order of the apply: the participants; containers closed and Stands called back; blocks, block entities and
 * chunk attachments of the loaded chunks; entities; players; level data and world saved data. What is not in memory
 * (unloaded chunks, entities stored with them, offline players) is settled by the commit through the pending
 * store.</p>
 *
 * <p>A session of a square goes the same way with less: see {@link rotp.core.api.history.WholeWorldRequest.Range#SQUARE}.</p>
 */
public final class WholeWorldRewind implements RewindTransaction {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** The region of rule G1's event: the whole level. */
	private static final AABB WHOLE_LEVEL = new AABB(-3.0E7, -4096.0, -3.0E7, 3.0E7, 4096.0, 3.0E7);

	private record ChunkWork(ServerLevel level, LevelChunk chunk, long pos, @Nullable ChunkPage page,
			@Nullable ChunkImage image) {}

	private record PatchWork(ServerLevel level, long pos, @Nullable ChunkPage page, @Nullable ChunkImage image) {}

	private record ChunkContents(@Nullable ChunkPage page, @Nullable ChunkImage image) {}

	private record PlayerStep(UUID uuid, EntityImage marked) {}

	private record Rider(UUID player, UUID vehicle, Vec3 at, int seat, int seats) {}

	private record AttachmentUndo(LevelChunk chunk, @Nullable CompoundTag before, @Nullable CompoundTag after) {}

	private final HistoryRuntime runtime;
	private final WholeWorldSessionImpl session;
	/** With all who are left alone besides those the caller names. */
	private RewindRequest request;
	/** Whom the caller names. */
	private final Set<UUID> named;
	private final Rewinder rewinder;
	private final HistoryRefusal refusal;
	private final int serial;

	private final List<ChunkWork> loaded = new ArrayList<>();
	private final List<PatchWork> later = new ArrayList<>();
	private final List<Runnable> deferredChanges = new ArrayList<>();
	private final List<CompoundTag> displacedData = new ArrayList<>();
	private EntityWork.Plan entities = new EntityWork.Plan();
	private final List<PlayerStep> players = new ArrayList<>();
	private final List<Map.Entry<UUID, EntityImage>> offline = new ArrayList<>();
	private int playersLeft;
	@Nullable private GiveBack giveBack;
	@Nullable private KeptStands kept;
	private WorldDataWork.Plan worldData = new WorldDataWork.Plan();
	private int stagedBlocks;
	private long stageNanos;

	private final List<BlockWork.Undo> blockUndo = new ArrayList<>();
	private final List<BlockWork.BlockEntityUndo> blockEntityUndo = new ArrayList<>();
	private final List<AttachmentUndo> attachmentUndo = new ArrayList<>();
	private final Map<ServerLevel, List<BlockPos>> restored = new IdentityHashMap<>();
	private final Map<ServerLevel, BlockReturn> returns = new LinkedHashMap<>();
	/** In the order of {@link #loaded}. */
	private final List<BlockReturn.Share> shares = new ArrayList<>();
	private final List<Runnable> participantInverses = new ArrayList<>();
	private final List<PlayerStep> playersReloaded = new ArrayList<>();
	private final Map<UUID, EntityImage> playersBefore = new HashMap<>();
	/** What a player had in an open menu and no room for in the inventory: it lies there again if this is taken back. */
	private final List<ItemEntity> fallen = new ArrayList<>();
	/** What a player who goes back has no room for: stacks of the mark, and items proof against Stands. */
	private final Map<UUID, List<ItemStack>> playersOver = new LinkedHashMap<>();
	private final List<Rider> riders = new ArrayList<>();
	/** Players whose Stand was out until this rewind called it back, with what it held. */
	private final Map<UUID, StandHands> playerStandsCalledBack = new LinkedHashMap<>();
	/** What the Stands of the players who went back held at the mark. */
	private final Map<UUID, StandHands> playerHands = new HashMap<>();
	private final int[] blockEntityCounts = new int[2];
	private int blocksRestored;
	private int chunkAttachmentsRestored;
	private final Map<PendingStore, PendingStore.Publication> pending = new IdentityHashMap<>();
	private long applyNanos;
	private boolean started;
	private boolean applied;
	@Nullable private Status recoveryStatus;
	private boolean committed;

	private WholeWorldRewind(HistoryRuntime runtime, WholeWorldSessionImpl session, RewindRequest request,
			Set<UUID> named, HistoryRefusal refusal) {
		this.runtime = runtime;
		this.session = session;
		this.request = request;
		this.named = named;
		this.rewinder = rewinderOf(session, request);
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
			return new WholeWorldRewind(runtime, session, request, request.untouched(), refusal);
		}
		long start = System.nanoTime();
		// what went from one to another in the work before this is no part of the rewind
		runtime.items.look();
		Map<UUID, Entity> live = EntityWork.liveEntities(runtime.server);
		return runtime.inRewindOf(session, () -> {
			RewindRequest effective = session.ofSquare() ? leavingWhoWasNeverThere(runtime.server, session, request) : request;
			if (request.respectsTimeImmunities()) {
				effective = excludingImmuneEntities(runtime.server, session, effective, live);
			}
			WholeWorldRewind rewind = new WholeWorldRewind(runtime, session, effective, request.untouched(),
					HistoryRefusal.NONE);
			rewind.plan(live);
			rewind.stageNanos = System.nanoTime() - start;
			return rewind;
		});
	}

	/** Players who stayed out of the square are as good as named in the request. */
	private static RewindRequest leavingWhoWasNeverThere(MinecraftServer server, WholeWorldSessionImpl session,
			RewindRequest request) {
		Set<UUID> untouched = new HashSet<>(session.players.keySet());
		server.getPlayerList().getPlayers().forEach(player -> untouched.add(player.getUUID()));
		untouched.removeAll(session.playersReached());
		return request.leaving(untouched.toArray(UUID[]::new));
	}

	private static Rewinder rewinderOf(WholeWorldSessionImpl session, RewindRequest request) {
		return new Rewinder(session.source(), request.rewinder());
	}

	// ---- stage

	private static RewindRequest excludingImmuneEntities(MinecraftServer server, WholeWorldSessionImpl session,
			RewindRequest request, Map<UUID, Entity> live) {
		Rewinder rewinder = rewinderOf(session, request);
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
			if (isTimeImmune(session, server, uuid, entity, marked, rewinder)) {
				untouched.add(uuid);
			}
		}
		return untouched.equals(request.untouched()) ? request : request.leaving(untouched.toArray(UUID[]::new));
	}

	private static boolean isTimeImmune(WholeWorldSessionImpl session, MinecraftServer server, UUID uuid,
			@Nullable Entity entity, @Nullable EntityImage marked, Rewinder rewinder) {
		ResourceKey<Level> current = null;
		if (entity != null && entity.level() instanceof ServerLevel level) {
			current = level.dimension();
			if (TimeImmunities.exemptFromRewind(entity, rewindPointIn(session, current), rewinder)) {
				return true;
			}
		}
		else {
			var lastPlace = session.ledger.lastPlace.get(uuid);
			if (lastPlace != null) {
				current = lastPlace.dimension();
				if (isTimeImmuneIn(session, server, uuid, current, rewinder)) {
					return true;
				}
			}
		}
		return marked != null && !marked.dimension().equals(current)
				&& isTimeImmuneIn(session, server, uuid, marked.dimension(), rewinder);
	}

	private static boolean isTimeImmuneIn(WholeWorldSessionImpl session, MinecraftServer server, UUID uuid,
			ResourceKey<Level> dimension, Rewinder rewinder) {
		return TimeImmunities.exemptFromRewind(server.getLevel(dimension), uuid, rewindPointIn(session, dimension), rewinder);
	}

	/** For a level without an image, under a square all but one, the session's own mark: who is there can be proof too. */
	private static long rewindPointIn(WholeWorldSessionImpl session, ResourceKey<Level> dimension) {
		LevelImage image = session.levels.get(dimension);
		return image != null ? image.gameTime : session.markGameTime();
	}

	private void plan(Map<UUID, Entity> live) {
		MinecraftServer server = runtime.server;
		Map<ResourceKey<Level>, HeldByTimeStop> held = new HashMap<>();
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = session.levels.get(level.dimension());
			if (image == null || session.ofSquare()) {
				continue;
			}
			held.put(level.dimension(), HeldByTimeStop.of(level, image.gameTime, WHOLE_LEVEL,
					stopper -> TimeImmunities.exemptFromRewind(stopper, image.gameTime, rewinder)));
		}
		request = leavingTheTurnedWhole(live, held);
		Set<UUID> staying = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			HeldByTimeStop ofLevel = held.get(player.level().dimension());
			if (!session.players.containsKey(player.getUUID()) || request.untouched().contains(player.getUUID())
					|| (ofLevel != null && ofLevel.holds(player))) {
				staying.add(player.getUUID());
			}
		}
		giveBack = new GiveBack(runtime, session, request, rewinder, staying, live, named);
		if (giveBack.origins != null) {
			request = request.leaving(giveBack.origins.beings());
		}
		kept = new KeptStands(runtime, session, named, request.untouched(), giveBack.origins, giveBack.returned);
		staying.forEach(uuid -> kept.stays(requirePlayer(uuid)));
		giveBack.placesLeft().forEach(kept::stays);
		live.values().stream().filter(entity -> request.untouched().contains(entity.getUUID())
				|| EntityWork.isHeld(held, entity)).forEach(kept::stays);
		kept.othersStay(live);
		live.values().forEach(kept::liesThere);
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = session.levels.get(level.dimension());
			if (image != null) {
				planChunks(level, image);
			}
		}
		entities = EntityWork.stage(session, request, live, held, kept, server.registryAccess(),
				PendingStore.tombstoneAdmission(PendingStore.existingGlobal(server)));
		rememberStoredEntities();
		entities.goesOn = true;
		entities.mountsAnywhere = !session.ofSquare();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID uuid = player.getUUID();
			if (staying.contains(uuid)) {
				playersLeft++;
				continue;
			}
			CompoundTag now = EntityImages.savePlayer(player);
			EntityImage marked = asAsked(request, uuid, kept.without(session.players.get(uuid), () -> now), now::copy);
			// a Stand that is out is no saved data: a player is as at the mark only if his Stand is out or away as then.
			// Another mod's menu may hold what no data says
			CompoundTag comparable = AttachmentHistory.playerSnapshot(now);
			if (EntityImages.same(marked, EntityImages.image(player, comparable), comparable)
					&& StandLinks.isOut(player) == session.standsOut.contains(uuid) && !OpenMenus.isOfAnotherMod(player)) {
				playersLeft++;
				continue;
			}
			players.add(new PlayerStep(uuid, marked));
		}
		for (Map.Entry<UUID, EntityImage> entry : session.players.entrySet()) {
			UUID uuid = entry.getKey();
			if (server.getPlayerList().getPlayer(uuid) == null && !request.untouched().contains(uuid)) {
				Supplier<CompoundTag> now = () -> PendingWork.dataOfAbsentPlayer(server, uuid);
				List<WholeWorldSessionImpl> missing = runtime.wholeWorldSessions().stream()
						.filter(mark -> follows(mark) && mark.ofSquare() && !mark.players.containsKey(uuid)).toList();
				boolean countDiscs = session.request().survivesRewinds() && session.ofSquare();
				if (countDiscs || !missing.isEmpty()) {
					CompoundTag before = now.get();
					if (before != null) {
						if (countDiscs) displacedData.add(before);
						if (!missing.isEmpty()) rememberAbsentPlayer(uuid, before, missing);
					}
					now = () -> before != null ? before.copy() : null;
				}
				offline.add(Map.entry(uuid, asAsked(request, uuid, kept.without(entry.getValue(), now), now)));
			}
		}
		if (!session.ofSquare()) {
			worldData = WorldDataWork.stage(session, server);
		}
	}

	/**
	 * A creature that has turned since the mark is one and the same: if it stays as it is now, it does not come back as what
	 * it was beside that, and if it does not come back, it is not taken away either.
	 */
	private RewindRequest leavingTheTurnedWhole(Map<UUID, Entity> live, Map<ResourceKey<Level>, HeldByTimeStop> held) {
		EntityLedger ledger = session.ledger;
		Set<UUID> untouched = request.untouched();
		Set<UUID> whole = new HashSet<>();
		ledger.turned.forEach((body, atMark) -> {
			Entity now = live.get(body);
			if (untouched.contains(body) || untouched.contains(atMark) || now != null && EntityWork.isHeld(held, now)
					|| !live.containsKey(atMark) && EntityWork.isGoneForGood(ledger, atMark)) {
				whole.addAll(ledger.idsOf(atMark));
			}
		});
		return untouched.containsAll(whole) ? request : request.leaving(whole.toArray(UUID[]::new));
	}

	/**
	 * The form in which the caller has somebody come back; the image itself if the request says nothing of it.
	 *
	 * @param now gives a copy of their data before the rewind, null as in {@link ReturnForm}
	 */
	static EntityImage asAsked(RewindRequest request, UUID uuid, EntityImage then, Supplier<CompoundTag> now) {
		ReturnForm form = request.returnForm();
		return form == null ? then : new EntityImage(TagBytes.of(form.of(uuid, then.data().decode(), now.get())),
				then.dimension(), then.vehicle(), then.chunk());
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
		if (leavesBlocks()) {
			ChunkContents contents = withoutBlocksLeft(level, image.gameTime, new ChunkPos(pos), page, marked);
			page = contents.page();
			marked = contents.image();
		}
		marked = kept.without(marked);
		if (chunk == null) {
			later.add(new PatchWork(level, pos, page, marked));
		}
		else {
			loaded.add(new ChunkWork(level, chunk, pos, page, marked));
			stagedBlocks += page != null ? page.size() : 0;
		}
	}

	private boolean leavesBlocks() {
		return request.respectsTimeImmunities() || giveBack.origins != null;
	}

	private boolean isLeft(ServerLevel level, BlockPos pos, long rewindPoint) {
		return giveBack.origins != null && giveBack.placesLeft().contains(GlobalPos.of(level.dimension(), pos))
				|| request.respectsTimeImmunities() && TimeImmunities.exemptFromRewind(level, pos, rewindPoint, rewinder);
	}

	// Use the same decision for a position's block and saved data. This also filters patches before they can be
	// committed to disk and ensures the inverse sees only positions the rewind actually wrote.
	private ChunkContents withoutBlocksLeft(ServerLevel level, long rewindPoint, ChunkPos chunk,
			@Nullable ChunkPage page, @Nullable ChunkImage marked) {
		int minY = level.getMinBuildHeight();
		ChunkPage blocks = page;
		if (page != null) {
			for (var record : page.entries()) {
				int packed = record.getIntKey();
				BlockPos pos = ChunkPage.unpack(packed, chunk, minY);
				if (isLeft(level, pos, rewindPoint)) {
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
						: isLeft(level, pos, rewindPoint);
				if (exempt) {
					if (data == marked) {
						data = marked.copy();
					}
					data.remove(pos);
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
	public RewindRequest request() {
		return request;
	}

	@Override
	public AtomicRollbackJournal.Entry asJournalEntry(String id) {
		return AtomicRollbackJournal.entry(id, () -> rewinding(this::apply), () -> rewinding(this::rollback));
	}

	private void rewinding(Runnable part) {
		runtime.inRewindOf(session, () -> {
			part.run();
			return null;
		});
	}

	@Override
	public boolean run() {
		if (!ready()) {
			return false;
		}
		AtomicRollbackJournal.Outcome outcome =
				AtomicRollbackJournal.apply(List.of(asJournalEntry("world_history.rewind")));
		if (!outcome.applied()) {
			LOGGER.error("World history: the rewind of session {} of {} failed ({})", session.id(),
					session.source(), outcome.status(), outcome.failure());
			return false;
		}
		commit();
		return committed;
	}

	@Override
	public Status status() {
		return recoveryStatus != null ? recoveryStatus : RewindTransaction.super.status();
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
		if (recoveryStatus != null) {
			// The plan is useful before apply. After a failure none of it is a confirmed restoration.
			return new RewindSummary(0, 0, 0, blockEntityCounts[1], 0, 0, 0, 0, entities.unchanged, entities.left,
					0, 0, 0, worldData.skipped, stageNanos, applyNanos);
		}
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
		runtime.pinForRewind(session);
		started = true;
		runtime.items.moves.goDeaf();
		if (!session.ofSquare()) {
			NeoForge.EVENT_BUS.post(new WorldRewindEvent.Pre(server, session, request));
		}
		runtime.beginApply();
		session.rewinding = true;
		try {
			if (!session.ofSquare()) {
				restoreParticipants(server);
			}
			for (PlayerStep step : players) {
				ServerPlayer player = requirePlayer(step.uuid());
				closeMenu(player);
				// The mark already accounts for whatever the Stand drops on recall.
				runtime.guardJoins(true);
				try {
					StandHands held = StandLinks.recall(player);
					if (held != null) {
						playerStandsCalledBack.put(step.uuid(), held);
					}
				}
				finally {
					runtime.guardJoins(false);
				}
			}
			if (giveBack.returned != null) giveBack.returned.apply();
			applyChunks();
			PendingStore.Publication global = publication(PendingStore.global(server));
			recordRiders(server);
			EntityWork.apply(runtime, entities, global.reserveEpoch());
			Set<UUID> reloading = new HashSet<>();
			for (PlayerStep step : players) {
				ServerPlayer player = requirePlayer(step.uuid());
				playersReloaded.add(step);
				reloading.add(step.uuid());
				PlayerWork.Reloaded back = PlayerWork.reload(runtime, player, step.marked(), session, request,
						playersOver.get(step.uuid()));
				playerHands.put(step.uuid(), back.hands());
				mount(back.player(), step.marked(), !session.ofSquare());
			}
			keepSeats(reloading);
			WorldDataWork.apply(worldData);
			kept.correctTheRecord();
			preparePending(global);
			giveBack.prepareCut(entities, blockUndo, blockEntityUndo);
			applied = true;
		}
		finally {
			session.rewinding = false;
			runtime.endApply();
			applyNanos = System.nanoTime() - start;
		}
	}

	private void restoreParticipants(MinecraftServer server) {
		for (HistoryParticipant participant : HistoryParticipants.all()) {
			TagBytes marked = session.participantData.get(participant.id());
			AtomicRollbackJournal.Entry step = participant.prepareRestore(server, session,
					marked != null ? marked.decode() : null, request);
			if (step != null) {
				participantInverses.add(step.inverse());
				step.apply().run();
			}
		}
	}

	// Closing moves what lies in the menu to the inventory, so what the player has is looked at only after it.
	private void closeMenu(ServerPlayer player) {
		int fallenBefore = fallen.size();
		runtime.catchItems(fallen);
		try {
			OpenMenus.close(player);
		}
		finally {
			runtime.guardJoins(false);
		}
		// what fell because the bag is full is at the mark's place again, except for this
		List<ItemStack> over = new ArrayList<>();
		fallen.stream().skip(fallenBefore).forEach(item -> over.addAll(StandProofHistory.looseStacks(item.getItem())));
		playersOver.put(player.getUUID(), over);
		playersBefore.put(player.getUUID(), EntityImages.image(player));
	}

	private ServerPlayer requirePlayer(UUID uuid) {
		ServerPlayer player = runtime.server.getPlayerList().getPlayer(uuid);
		if (player == null) {
			throw new IllegalStateException("Missing online player in history rewind " + uuid);
		}
		return player;
	}

	private PendingStore.Publication publication(PendingStore store) {
		return pending.computeIfAbsent(store, PendingStore::preparePublication);
	}

	private boolean follows(WholeWorldSessionImpl mark) {
		return mark != session && mark.recording()
				&& (mark.request().survivesRewinds() || session.request().survivesRewinds());
	}

	/** A later login will see the publication instead of the file the player left at the square mark. */
	private void rememberAbsentPlayer(UUID uuid, CompoundTag before, List<WholeWorldSessionImpl> marks) {
		PendingStore store = PendingStore.existingGlobal(runtime.server);
		EntityImage waiting = store != null ? store.player(uuid) : null;
		if (waiting != null) {
			deferredChanges.add(() -> marks.forEach(mark -> mark.displacedPlayer(uuid, waiting)));
			return;
		}
		CompoundTag saved = AttachmentHistory.playerSnapshot(before.copy());
		CompoundTag root = saved.getCompound("RootVehicle");
		UUID vehicle = root.hasUUID("Attach") ? root.getUUID("Attach") : null;
		saved.remove("RootVehicle");
		saved.remove("recipeBook");
		ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(saved.getString("Dimension")));
		EntityImage displaced = new EntityImage(TagBytes.of(saved), dimension, vehicle,
				ChunkPos.asLong(BlockPos.containing(EntityCopies.positionOf(saved))));
		deferredChanges.add(() -> marks.forEach(mark -> mark.displacedPlayer(uuid, displaced)));
	}

	private void rememberStoredEntities() {
		if (entities.tombstones.isEmpty()) return;
		for (WholeWorldSessionImpl mark : runtime.wholeWorldSessions()) {
			if (!follows(mark)) continue;
			for (UUID uuid : entities.tombstones) {
				EntityLedger.Place place = session.ledger.lastPlace.get(uuid);
				boolean known = mark.ledger.marked.containsKey(uuid) || mark.ledger.created.contains(uuid);
				if (!known && (place == null || !mark.reaches(place.dimension(), place.chunk()))) continue;
				deferredChanges.add(() -> {
					if (entities.settled.contains(uuid)) {
						mark.displacedEntity(uuid, known ? null : place, entities.stamped.contains(uuid));
					}
				});
			}
		}
	}

	private void preparePending(PendingStore.Publication global) {
		if (giveBack.returned != null) giveBack.returned.prepare(this::publication);
		for (PatchWork work : later) {
			preparePatch(work);
		}
		for (UUID uuid : entities.tombstones) {
			global.tombstone(uuid);
			kept.displacedDiscs.putAll(session.carriedDiscs.getOrDefault(uuid, Map.of()));
		}
		entities.stamped.forEach(global::renew);
		session.ledger.displaced.forEach((uuid, stamp) -> {
			if (!request.untouched().contains(uuid)
					&& (!session.ledger.created.contains(uuid) || entities.settled.contains(uuid))) {
				global.reinstate(uuid, stamp);
				deferredChanges.add(() -> session.forgetDisplaced(uuid));
			}
		});
		for (Map.Entry<UUID, EntityImage> player : offline) {
			global.player(player.getKey(), player.getValue());
		}
	}

	private void preparePatch(PatchWork work) {
		ServerLevel level = work.level();
		long pos = work.pos();
		LevelImage image = session.levels.get(level.dimension());
		PendingStore queue = PendingStore.of(level);
		ChunkPatch current = queue.patch(pos);
		PendingStore.Publication store = publication(queue);
		ChunkPatch fresh = ChunkPatch.of(store.reserveSequence(), session.id(), level.getMinBuildHeight(),
				work.page(), work.image());
		if (image.beforePatch.containsKey(pos)) {
			ChunkPatch prior = image.beforePatch.get(pos);
			if (!image.seen.contains(pos)) fresh.fromDisk(prior);
			else if (prior != null) fresh.fillFrom(prior);
			ChunkPatch left = current == null || !leavesBlocks() ? null
					: current.keeping(new ChunkPos(pos), at -> isLeft(level, at, image.gameTime));
			store.replace(pos, fresh, left);
			deferredChanges.add(() -> session.forgetPatch(image, pos));
		}
		else {
			store.patch(pos, fresh);
		}
		if (session.ofSquare() && session.request().survivesRewinds()) {
			if (current != null) current.forEachBlockEntity(data -> {
				if (!leavesBlocks() || !isLeft(level, BlockEntity.getPosFromTag(data), image.gameTime)) displacedData.add(data);
			});
			fresh.forEachBlockEntity(data -> kept.returningDiscs.putAll(SingleStacks.discs(data, level.registryAccess())));
			session.storedDiscs.forEach((place, discs) -> {
				if (place.dimension().equals(level.dimension()) && new ChunkPos(place.pos()).toLong() == pos
						&& (!leavesBlocks() || !isLeft(level, place.pos(), image.gameTime))) {
					if (image.seen.contains(pos)) kept.displacedDiscs.putAll(discs);
					else if (image.beforePatch.get(pos) == null) kept.returningDiscs.putAll(discs);
				}
			});
		}
		for (WholeWorldSessionImpl mark : runtime.wholeWorldSessions()) {
			if (follows(mark) && mark.reaches(level.dimension(), pos)) {
				deferredChanges.add(() -> mark.displacedPatch(level.dimension(), pos, current));
			}
		}
	}

	private void applyChunks() {
		for (ChunkWork work : loaded) {
			shares.add(returns.computeIfAbsent(work.level(), level -> new BlockReturn(level, false))
					.add(work.chunk(), work.page(), work.image()));
		}
		returns.values().forEach(BlockReturn::prepare);
		returns.forEach((level, blocks) -> blocksRestored += blocks.writeBlocks(session, blockUndo,
				restored.computeIfAbsent(level, key -> new ArrayList<>())));
		returns.values().forEach(blocks -> blocks.writeContents(blockEntityUndo, blockEntityCounts));
		OpenMenus.closeNear(runtime.server, blockUndo, blockEntityUndo);
		for (ChunkWork work : loaded) {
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
				Sampler::isOwnStamp);
		chunk.setUnsaved(true);
	}

	// Players are not part of the entity work, so a vehicle it takes out drops them.
	private void recordRiders(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Entity vehicle = player.getVehicle();
			if (vehicle != null) {
				riders.add(new Rider(player.getUUID(), vehicle.getUUID(), vehicle.position(),
						vehicle.getPassengers().indexOf(player), vehicle.getPassengers().size()));
			}
		}
		// the first seat steers
		riders.sort(Comparator.comparingInt(Rider::seat));
	}

	/**
	 * A rider the rewind does not restore keeps his seat in a vehicle put back where it is, if it still has room for
	 * him. One that goes back elsewhere goes without him: he stays where he is, as the rewind leaves him.
	 */
	private void keepSeats(Set<UUID> reloading) {
		for (Rider rider : riders) {
			ServerPlayer player = runtime.server.getPlayerList().getPlayer(rider.player());
			if (player == null || !player.isAlive() || reloading.contains(rider.player()) || player.getVehicle() != null) {
				continue;
			}
			Entity vehicle = player.serverLevel().getEntity(rider.vehicle());
			if (vehicle != null && vehicle != player && !vehicle.isRemoved()
					&& vehicle.position().distanceToSqr(rider.at()) < 1.0 && vehicle.getPassengers().size() < rider.seats()) {
				player.startRiding(vehicle, true);
			}
		}
	}

	private void remount(Rider rider) {
		ServerPlayer player = runtime.server.getPlayerList().getPlayer(rider.player());
		Entity vehicle = player != null ? player.serverLevel().getEntity(rider.vehicle()) : null;
		if (vehicle != null && vehicle != player && !vehicle.isRemoved() && player.getVehicle() != vehicle
				&& !player.startRiding(vehicle, true)) {
			throw new IllegalStateException("Could not remount history player " + player.getUUID());
		}
	}

	/** @param anywhere whether he is taken to what he rode; if not, he only gets on if it is where he is */
	private void mount(ServerPlayer player, EntityImage image, boolean anywhere) {
		if (image.vehicle() == null || !player.level().dimension().equals(image.dimension())) {
			return;
		}
		Entity vehicle = player.serverLevel().getEntity(image.vehicle());
		if (vehicle != null && vehicle != player && !vehicle.isRemoved()
				&& (anywhere || EntityWork.isBeside(player, vehicle))) {
			if (player.getVehicle() != vehicle && !player.startRiding(vehicle, true)) {
				throw new IllegalStateException("Could not remount history player " + player.getUUID());
			}
		}
	}

	// ---- inverse

	private void rollback() {
		if (!started || committed || recoveryStatus != null) {
			return;
		}
		recoveryStatus = Status.INVERSE_FAILED;
		applied = false;
		pending.clear();
		Recovery recovery = new Recovery();
		runtime.beginApply();
		session.rewinding = true;
		try {
			recovery.attempt(() -> WorldDataWork.undo(worldData));
			for (int index = playersReloaded.size() - 1; index >= 0; index--) {
				PlayerStep step = playersReloaded.get(index);
				recovery.attempt(() -> PlayerWork.undo(runtime, requirePlayer(step.uuid()), playersBefore.get(step.uuid())));
			}
			for (ItemEntity item : fallen) {
				recovery.attempt(() -> {
					if (!Leftovers.enter(item)) {
						throw new IllegalStateException("Could not lay " + item.getItem() + " down again");
					}
				});
			}
			fallen.clear();
			recovery.attempt(() -> EntityWork.undo(runtime, entities));
			// The player's former vehicle may itself just have been recreated.
			for (Rider rider : riders) {
				recovery.attempt(() -> remount(rider));
			}
			riders.clear();
			for (PlayerStep step : playersReloaded) {
				recovery.attempt(() -> mount(requirePlayer(step.uuid()), playersBefore.get(step.uuid()), true));
			}
			playersReloaded.clear();
			for (int index = attachmentUndo.size() - 1; index >= 0; index--) {
				AttachmentUndo step = attachmentUndo.get(index);
				recovery.attempt(() -> restoreAttachments(step.chunk(), step.after(), step.before(),
						step.chunk().getLevel().registryAccess()));
			}
			attachmentUndo.clear();
			recovery.attempt(() -> BlockWork.undoBlockEntities(blockEntityUndo));
			recovery.attempt(() -> BlockWork.undo(blockUndo, session));
			if (giveBack.returned != null) giveBack.returned.undo(recovery::attempt);
		}
		finally {
			session.rewinding = false;
			recovery.attempt(runtime::endApply);
		}
		Map<UUID, StandHands> stands = new LinkedHashMap<>(playerStandsCalledBack);
		stands.putAll(entities.standsCalledBack);
		stands.forEach((uuid, held) -> {
			recovery.attempt(() -> callOut(uuid));
			recovery.attempt(() -> giveHands(uuid, held));
		});
		for (int index = participantInverses.size() - 1; index >= 0; index--) {
			recovery.attempt(participantInverses.get(index));
		}
		participantInverses.clear();
		restored.clear();
		returns.clear();
		shares.clear();
		playersBefore.clear();
		playersOver.clear();
		playerHands.clear();
		recovery.throwIfFailed();
		recoveryStatus = Status.ROLLED_BACK;
	}

	private void callOut(UUID uuid) {
		LivingEntity user = living(uuid);
		if (user != null) {
			StandLinks.callOut(user);
		}
	}

	/** What the Stand of somebody held whom the rewind leaves as they were. */
	private void giveHands(UUID uuid, StandHands held) {
		LivingEntity user = living(uuid);
		if (user != null) {
			StandLinks.giveHands(user, held);
		}
		else if (!held.isEmpty()) {
			throw new IllegalStateException("Nobody is there with the id " + uuid + ", whose Stand held " + held.stacks());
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
		if (!applied || committed || recoveryStatus != null) {
			return;
		}
		rewinding(this::settle);
		if (!session.ofSquare()) {
			safely("writing what is held over the rewind", () -> runtime.worldRewound(session, request, rewinder));
		}
	}

	/** What there was of all that this rewind replaced or took away, as saved. Known until the inverse is let go of. */
	private List<CompoundTag> dataBefore() {
		List<CompoundTag> before = new ArrayList<>(displacedData);
		blockUndo.stream().map(BlockWork.Undo::previousBlockEntity).filter(Objects::nonNull).forEach(before::add);
		blockEntityUndo.stream().map(BlockWork.BlockEntityUndo::previous).filter(Objects::nonNull).forEach(before::add);
		Stream.of(entities.removals.stream().map(EntityWork.Removal::before),
				entities.returns.stream().map(EntityWork.Return::before), playersBefore.values().stream())
				.flatMap(Function.identity()).filter(Objects::nonNull).forEach(image -> before.add(image.data().decode()));
		return before;
	}

	/** All that is as at the mark now in the chunks and beings this rewind looked at, or will be as it comes into memory. */
	private List<TagBytes> dataAfter() {
		List<TagBytes> after = new ArrayList<>();
		Stream.concat(loaded.stream().map(ChunkWork::image), later.stream().map(PatchWork::image)).filter(Objects::nonNull)
				.forEach(image -> after.addAll(image.blockEntities.values()));
		Stream.of(entities.creations.stream().map(EntityWork.Creation::image),
				entities.returns.stream().map(EntityWork.Return::image), playersReloaded.stream().map(PlayerStep::marked),
				offline.stream().map(Map.Entry::getValue))
				.flatMap(Function.identity()).forEach(image -> after.add(image.data()));
		return after;
	}

	private void settle() {
		MinecraftServer server = runtime.server;
		for (PendingStore.Publication work : pending.values()) {
			work.publish();
		}
		pending.clear();
		committed = true;
		giveBack.commitCut();
		deferredChanges.forEach(Runnable::run);
		deferredChanges.clear();
		if (session.request().survivesRewinds() && !later.isEmpty()) PendingStore.refreshFlags(server);
		for (PatchWork work : later) {
			if (!leavesBlocks()) {
				session.dropPage(work.level().dimension(), work.pos());
			}
			else if (work.page() != null) {
				session.settlePage(work.level().dimension(), work.pos(), work.page());
			}
			LevelImage image = session.levels.get(work.level().dimension());
			// where something was left out, the chunk still differs from the mark
			if (image != null && work.image() == image.chunks.get(work.pos())) {
				image.unloadedChanged.remove(work.pos());
			}
		}
		// The positions and entities this rewind put back start again from the mark.
		for (int index = 0; index < loaded.size(); index++) {
			ChunkPage returned = shares.get(index).returned();
			if (returned != null) {
				session.settlePage(loaded.get(index).level().dimension(), loaded.get(index).pos(), returned);
			}
		}
		shares.clear();
		BlockJournal.changed();
		entities.restored().forEach(back -> session.ledger.idsOf(back.getUUID()).forEach(id -> runtime.goesOnAs(id, back)));
		session.settleLedger(entities.settled, entities.created);
		if (session.ofSquare()) {
			safely("keeping the record of the discs", () -> kept.moveTheRecord(this::dataBefore, this::dataAfter));
		}
		blockUndo.clear();
		blockEntityUndo.clear();
		attachmentUndo.clear();
		participantInverses.clear();
		playersBefore.clear();
		fallen.clear();
		if (session.ofSquare()) {
			Set<UUID> wentBack = new HashSet<>(session.playersReached());
			wentBack.removeAll(request.untouched());
			runtime.closeMarksAfter(session, request.rewinder(), mark -> mark.owner() != null && wentBack.contains(mark.owner()));
		}
		else {
			runtime.rewoundTo(session);
			runtime.closeMarksAfter(session, request.rewinder(), mark -> true);
		}

		// the rewind stands from here on: what follows may fail without taking it back
		if (giveBack.returned != null) safely("settling the returned stacks", giveBack.returned::finish);
		for (Map.Entry<ServerLevel, List<BlockPos>> written : restored.entrySet()) {
			safely("waking the restored blocks", () -> BlockWork.wake(written.getKey(), written.getValue()));
		}
		restored.clear();
		for (BlockReturn blocks : returns.values()) {
			safely("laying down what no longer fitted", blocks::finish);
		}
		returns.clear();
		safely("laying down what an entity no longer takes", entities::layLeftovers);
		playersOver.forEach((uuid, stacks) -> safely("laying down what a player has no room for", () -> {
			ServerPlayer player = requirePlayer(uuid);
			Leftovers.lay(player.serverLevel(), player.position(), stacks);
		}));
		playersOver.clear();
		for (PlayerStep step : playersReloaded) {
			ServerPlayer player = server.getPlayerList().getPlayer(step.uuid());
			if (player != null) {
				standAsAtTheMark(player, playerHands.get(step.uuid()), playerStandsCalledBack.get(step.uuid()));
			}
		}
		for (UUID uuid : entities.standsStillOut) {
			safely("calling a Stand out again", () -> callOut(uuid));
			safely("giving a Stand what it held", () -> giveHands(uuid, entities.standsCalledBack.get(uuid)));
		}
		for (Entity restored : entities.restored()) {
			if (restored instanceof LivingEntity living) {
				UUID uuid = living.getUUID();
				standAsAtTheMark(living, session.heldByStands.get(uuid), entities.standsCalledBack.get(uuid));
			}
		}
		// The records of who holds which Stand (the taken count and the uniqueness rules' registry) went back with the
		// world's saved data, or stayed where a server leaves that data alone. Either way they must say what each
		// player's data says now: a player the rewind left alone holds what he holds, online or not, and any other who
		// is offline gets the mark's data with the world's next save.
		safely("recording who has which Stand", () -> {
			server.getPlayerList().getPlayers().forEach(PlayerWork::recordStand);
			for (Map.Entry<UUID, EntityImage> player : offline) {
				CompoundTag saved = player.getValue().data().decode();
				StandUniqueness.syncOffline(server, player.getKey(), saved);
				if (session.ofSquare()) {
					kept.recordAway(player.getKey(), saved);
				}
			}
			kept.recordThoseAway(request.untouched());
			kept.recordCreatures(request.untouched());
		});
		if (worldData.changesTime()) {
			safely("sending the time", server::forceTimeSynchronization);
		}
		LivingEntity user = request.rewinder() != null ? living(request.rewinder()) : null;
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = session.levels.get(level.dimension());
			if (image != null && !session.ofSquare()) {
				safely("ending the time abilities begun after the mark",
						() -> RewindAppliedEvent.post(user, level, image.gameTime, WHOLE_LEVEL, session.source(),
								request.untouched()));
			}
		}
		for (Entity restored : entities.restored()) {
			safely("holding a restored entity in stopped time", () -> TimeStopState.repinOrReleaseOnServer(restored));
		}
		for (PlayerStep step : playersReloaded) {
			ServerPlayer player = server.getPlayerList().getPlayer(step.uuid());
			if (player != null) {
				safely("holding a restored player in stopped time", () -> TimeStopState.repinOrReleaseOnServer(player));
			}
		}
		safely("giving back what those who stay had parted with", () -> giveBack.pay(kept));
		RewindSummary summary = summary();
		if (session.ofSquare()) {
			FateRuntime fate = FateRuntime.of(server);
			if (fate != null) {
				safely("telling the fate ledgers", () -> fate.landed(session));
			}
		}
		else {
			safely("telling the listeners", () -> NeoForge.EVENT_BUS.post(new WorldRewindEvent.Post(server, session, request,
					summary)));
		}
		LOGGER.debug("World history: session {} of {} rewound the world to game time {}: {}", session.id(),
				session.source(), session.markGameTime(), summary);
	}

	/**
	 * @param held     what the user's Stand held at the mark; null for nothing
	 * @param recalled what it held when this rewind called it back; null if none was out
	 */
	private void standAsAtTheMark(LivingEntity user, @Nullable StandHands held, @Nullable StandHands recalled) {
		if (session.standsOut.contains(user.getUUID())) {
			safely("calling a Stand out again", () -> StandLinks.callOut(user));
		}
		if (held != null || recalled != null) {
			safely("giving a Stand what it held", () -> StandLinks.returnHands(user, held != null ? held : StandHands.EMPTY,
					recalled != null ? recalled : StandHands.EMPTY));
		}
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
