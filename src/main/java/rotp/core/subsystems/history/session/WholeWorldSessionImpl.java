package rotp.core.subsystems.history.session;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.history.HistoryUsage;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.StandHands;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.apply.WholeWorldRewind;
import rotp.core.subsystems.history.area.SingleStacks;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.HistoryImagePool.SessionImageRefs;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.SavedImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.journal.SavedDataJournal;
import rotp.core.subsystems.history.pending.ChunkPatch;
import rotp.core.subsystems.history.world.InMemoryEntities;
import rotp.core.subsystems.history.world.LoadedChunks;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.ServerLevelData;

/**
 * A whole-world session: the mark's image of every level and player, the block journal, and the entity ledger.
 * Everything here lives in memory and goes when the session closes.
 */
public final class WholeWorldSessionImpl extends AbstractSession implements WholeWorldSession {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** What a chunk near a player is counted as against the memory cap. */
	private static final int BYTES_PER_NEAR_CHUNK = 16;
	private static final int BYTES_PER_PLAYER_IN_SQUARE = 64;

	private final WholeWorldRequest request;
	private final SessionImageRefs images;
	private boolean failed;
	public final Map<ResourceKey<Level>, LevelImage> levels = new HashMap<>();
	public final EntityLedger ledger = new EntityLedger();
	public final Map<UUID, EntityImage> players = new HashMap<>();
	/** Only the disc ids in storage. Their containers and carriers need no second image. */
	public final Map<GlobalPos, Map<UUID, ResourceLocation>> storedDiscs = new HashMap<>();
	public final Map<UUID, Map<UUID, ResourceLocation>> carriedDiscs = new HashMap<>();
	/** The players who were in the square at some time since the mark. Empty under any other range. */
	private final Set<UUID> inSquare = new HashSet<>();
	/** The record of all discs and of who holds which Stand, as saved at the mark. Only under a square, which samples no saved data. */
	@Nullable private TagBytes standHolders;
	/** The record of the creatures' Stands at the mark; it is never changed, only replaced. */
	private Map<UUID, CreatureStandRegistry.Row> creatureStands = Map.of();
	/** Users, players and others, whose Stand was out at the mark. */
	public final Set<UUID> standsOut = new HashSet<>();
	/** What the Stands of users who are no players held, if anything. The image of a player says that itself. */
	public final Map<UUID, StandHands> heldByStands = new HashMap<>();
	public final Map<ResourceLocation, TagBytes> participantData = new LinkedHashMap<>();
	/**
	 * Set while this session's own rewind runs: the entities that rewind takes out and puts in are no change since the
	 * mark. What other code creates or destroys meanwhile still is.
	 */
	public boolean rewinding;
	private int blockEntities;
	private int savedData;
	/** The runtime's world clock at the mark: a rewind of this session sets the clock back to it. */
	private long worldClockAtMark;
	private int applySerialAtMark;
	/** Beyond any number until the mark is taken: what goes from one to another before it does not concern the mark. */
	private long movesAtMark = Long.MAX_VALUE;
	/** The chain this is a checkpoint of: it counts against the chain's cap, not the whole-world sessions'. */
	@Nullable private ChainSessionImpl chain;

	public WholeWorldSessionImpl(HistoryRuntime runtime, WholeWorldRequest request) {
		this(runtime, request, null, runtime.worldClock());
	}

	/** @param worldClock the clock of the tick whose end is the mark */
	public WholeWorldSessionImpl(HistoryRuntime runtime, WholeWorldRequest request, @Nullable ChainSessionImpl chain,
			long worldClock) {
		super(runtime, request.source(), request.owner(), State.OPENING);
		this.request = request;
		this.chain = chain;
		this.images = runtime.images.new SessionImageRefs(chain == null ? null : chain.images);
		this.worldClockAtMark = worldClock;
	}

	public WholeWorldRequest request() {
		return request;
	}

	public long worldClockAtMark() {
		return worldClockAtMark;
	}

	/** {@link HistoryRuntime#applySerial} at the mark: whatever was applied under a higher number came after it. */
	public int applySerialAtMark() {
		return applySerialAtMark;
	}

	/** Where in the runtime's list of moves those begin that came after the mark. */
	public long movesAtMark() {
		return movesAtMark;
	}

	/** The list of moves was cut before this mark by a rewind that left the mark standing. */
	public void movesAtMark(long number) {
		movesAtMark = number;
	}

	public boolean chained() {
		return chain != null;
	}

	/** Additional bytes charged when this checkpoint becomes an independent session. */
	public long landingCost() {
		return bytes + images.additionalOwnBytes();
	}

	public long reclaimableBytes() {
		return bytes + images.reclaimableChainBytes();
	}

	public void leaveChain() {
		images.transferToOwn();
		chain = null;
	}

	/** Whether a rewind of this session reaches only some of the chunks. */
	public boolean ranged() {
		return request.range() != WholeWorldRequest.Range.ALL_LOADED;
	}

	/** Whether it reaches the chunks of one square and the players who were in it, see {@link WholeWorldRequest.Range#SQUARE}. */
	public boolean ofSquare() {
		return request.square() != null;
	}

	@Override
	public Set<UUID> playersReached() {
		if (!ofSquare()) {
			return Set.copyOf(players.keySet());
		}
		// somebody who logs in joins the level before they are sampled
		Set<UUID> reached = new HashSet<>(inSquare);
		reached.retainAll(players.keySet());
		return reached;
	}

	@Override
	public List<Entity> beingsAway() {
		if (!ofSquare() || ledger.marked.isEmpty()) {
			return List.of();
		}
		List<Entity> away = new ArrayList<>();
		for (ServerLevel level : runtime.server.getAllLevels()) {
			InMemoryEntities.forEach(level, entity -> {
				if (!entity.isRemoved() && ledger.marked.containsKey(entity.getUUID())
						&& !reaches(level.dimension(), entity.chunkPosition().toLong())
						&& !StandProofHistory.isItself(entity)) {
					away.add(entity);
				}
			});
		}
		return away;
	}

	@Override
	public List<Being> beings() {
		List<Being> beings = new ArrayList<>();
		ledger.marked.forEach((uuid, marked) -> {
			CompoundTag then = marked.data().decode();
			beings.add(new Being(uuid, EntityType.by(then).orElse(null), then, ledger.destroyed.contains(uuid)));
		});
		ledger.created.forEach(uuid -> beings.add(new Being(uuid, null, null, false)));
		return beings;
	}

	/** See {@link #standHolders}; null if the mark has none. */
	@Nullable
	public TagBytes standHoldersAtMark() {
		return standHolders;
	}

	/** By the creature; not to be changed. */
	public Map<UUID, CreatureStandRegistry.Row> creatureStandsAtMark() {
		return creatureStands;
	}

	@Override
	public boolean reaches(ResourceKey<Level> dimension, ChunkPos chunk) {
		return reaches(dimension, chunk.toLong());
	}

	public boolean reaches(ResourceKey<Level> dimension, long chunk) {
		LevelImage image = levels.get(dimension);
		return image != null && (!ranged() || image.nearPlayers.contains(chunk));
	}

	// With a range the journal and the samples keep to it too (the owner's rule, and it saves memory): a chunk that
	// comes into a player's view later is sampled then, and goes back to that state, not to the mark's.
	@Override
	public boolean covers(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
		return reaches(dimension, ChunkPos.asLong(chunkX, chunkZ));
	}

	// Stop an individually impossible sample early. Only the chain may thin already active checkpoints.
	@Override
	protected boolean overLimit() {
		return chain == null ? runtime.wholeWorldBytes() > HistorySettings.maxMemoryBytes()
				: state == State.OPENING && bytes + images.bytes() > HistorySettings.chainMaxBytes();
	}

	@Override
	public HistoryUsage usage() {
		int chunks = 0;
		for (LevelImage image : levels.values()) {
			chunks += image.seen.size();
		}
		return new HistoryUsage(bytes + images.bytes(), journalledBlocks, ledger.marked.size(), blockEntities,
				players.size(), chunks, savedData);
	}

	@Override
	public RewindTransaction prepareRewind(RewindRequest rewind) {
		return WholeWorldRewind.stage(runtime, this, rewind);
	}

	@Override
	protected void free() {
		images.close();
		levels.clear();
		ledger.clear();
		players.clear();
		storedDiscs.clear();
		carriedDiscs.clear();
		inSquare.clear();
		standHolders = null;
		creatureStands = Map.of();
		standsOut.clear();
		heldByStands.clear();
		participantData.clear();
		blockEntities = 0;
		savedData = 0;
	}

	/** Whether a saved data name or a level attachment id is left alone by this session. */
	public boolean leaves(String name) {
		return HistoryPreservation.isWorldDataKept(name)
				|| HistorySettings.matches(HistorySettings.BUILT_IN_SAVED_DATA_DENY, name)
				|| HistorySettings.matches(HistorySettings.savedDataDenyList(), name)
				|| HistorySettings.matches(request.keptSavedData(), name)
				|| runtime.isHeldSavedData(name);
	}

	// ---- the mark

	/** Takes the mark's sample. The tick has ended: every level has finished it. */
	public void sample(MinecraftServer server) {
		HolderLookup.Provider registries = server.registryAccess();
		boolean worldData = HistorySettings.rewindSavedData() && !ofSquare();
		boolean ranged = ranged();
		creatureStands = CreatureStandRegistry.get(server).rows();
		if (request.square() != null) {
			sampleSquare(server, request.square(), registries);
		}
		else {
			for (ServerLevel level : server.getAllLevels()) {
				levels.put(level.dimension(), new LevelImage());
			}
		}
		// the players first: with a range their views say which chunks and entities are sampled at all
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			samplePlayer(player);
			LevelImage image = levels.get(player.level().dimension());
			if (ofSquare()) {
				noteInSquare(player);
			}
			else if (ranged && image != null) {
				player.getChunkTrackingView().forEach(chunk -> nearPlayer(image, chunk.toLong()));
			}
		}
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = levels.get(level.dimension());
			if (image == null) {
				continue;
			}
			image.gameTime = level.getGameTime();
			image.dayTime = level.getDayTime();
			if (level.getLevelData() instanceof ServerLevelData data && !(data instanceof DerivedLevelData)) {
				image.weather = new LevelImage.Weather(data.getClearWeatherTime(), data.getRainTime(),
						data.getThunderTime(), data.isRaining(), data.isThundering());
			}
			LoadedChunks.forEach(level, chunk -> {
				if (!ranged || image.nearPlayers.contains(chunk.getPos().toLong())) {
					sampleChunk(image, chunk, false);
				}
			});
			InMemoryEntities.forEach(level, entity -> {
				if (!ranged || image.nearPlayers.contains(entity.chunkPosition().toLong())) {
					sampleEntity(entity);
				}
			});
			if (worldData) {
				sampleWorldData(level, image, registries);
			}
		}
		markGameTime = server.overworld().getGameTime();
		worldClockAtMark = runtime.worldClock();
		applySerialAtMark = runtime.applySerial();
		movesAtMark = runtime.items.moves.mark();
		for (HistoryParticipant participant : HistoryParticipants.all()) {
			if (overBudget || state != State.OPENING) break;
			CompoundTag captured;
			try {
				captured = participant.captureAtMark(server, this);
			}
			catch (RuntimeException exception) {
				LOGGER.error("World history: participant {} failed at the mark", participant.id(), exception);
				continue;
			}
			if (state != State.OPENING) return;
			if (captured != null) {
				participantData.put(participant.id(), images.retain(TagBytes.of(captured)));
				grow(0);
			}
		}
		if (state == State.OPENING) state = State.OPEN;
	}

	private void sampleSquare(MinecraftServer server, WholeWorldRequest.Square square, HolderLookup.Provider registries) {
		if (server.getLevel(square.dimension()) == null) {
			throw new IllegalStateException("There is no level " + square.dimension().location());
		}
		LevelImage image = new LevelImage();
		levels.put(square.dimension(), image);
		ChunkPos.rangeClosed(square.center(), square.chunkRadius()).forEach(chunk -> nearPlayer(image, chunk.toLong()));
		CompoundTag saved = Sampler.savedData(StandHolders.FILE_NAME, StandHolders.get(server), registries);
		if (saved != null) {
			standHolders = images.retain(TagBytes.of(saved));
			grow(0L);
		}
	}

	private void noteInSquare(ServerPlayer player) {
		if (reaches(player.level().dimension(), player.chunkPosition().toLong()) && inSquare.add(player.getUUID())) {
			grow(BYTES_PER_PLAYER_IN_SQUARE);
		}
	}

	/** @param alone whether the chunk is in the middle of a load, a watch or a write */
	private void sampleChunk(LevelImage image, LevelChunk chunk, boolean alone) {
		if (overBudget || failed || state == State.CLOSED) return;
		long pos = chunk.getPos().toLong();
		if (!image.seen.add(pos)) {
			return;
		}
		ChunkImage sampled = alone ? sampleAlone(chunk) : Sampler.chunk(chunk, chunk.getLevel().registryAccess(), false);
		ChunkPatch prior = image.beforePatch.get(pos);
		if (prior != null) prior.atMark(chunk, sampled, createPage(chunk), this::onRecorded);
		if (!sampled.isEmpty()) {
			sampled.blockEntities.replaceAll((key, data) -> images.retain(data));
			if (sampled.attachments != null) sampled.attachments = images.retain(sampled.attachments);
			image.chunks.put(pos, sampled);
			blockEntities += sampled.blockEntities.size();
			grow(16L * sampled.blockEntities.size());
		}
	}

	@Override
	protected TagBytes exchange(TagBytes old, TagBytes complete) {
		TagBytes retained = images.retain(complete);
		images.release(old);
		grow(0L);
		return retained;
	}

	private EntityImage retain(EntityImage image) {
		TagBytes data = images.retain(image.data());
		return data == image.data() ? image : new EntityImage(data, image.dimension(), image.vehicle(), image.chunk());
	}

	private void sampleEntity(Entity entity) {
		if (overBudget || failed || state == State.CLOSED) return;
		if (entity.isRemoved() || !EntityImages.concerns(entity) || ledger.marked.containsKey(entity.getUUID())) {
			return;
		}
		CompoundTag saved = EntityImages.save(entity);
		if (saved != null) {
			EntityImage image = EntityImages.image(entity, AttachmentHistory.entitySnapshot(saved));
			ledger.marked.put(entity.getUUID(), retain(image));
			if (EntityCopies.inParts(saved)) {
				ledger.living.put(entity.getUUID(), new EntityLedger.Living(entity, saved));
			}
			if (entity instanceof LivingEntity living && StandLinks.isOut(living)) {
				standsOut.add(entity.getUUID());
				StandHands hands = StandLinks.handsOf(living);
				if (!hands.isEmpty()) {
					heldByStands.put(entity.getUUID(), hands);
				}
			}
			grow(56L);
		}
	}

	private void samplePlayer(ServerPlayer player) {
		if (overBudget || failed || state == State.CLOSED) return;
		if (players.containsKey(player.getUUID())) {
			return;
		}
		EntityImage image = EntityImages.image(player, AttachmentHistory.playerSnapshot(EntityImages.savePlayer(player)));
		players.put(player.getUUID(), retain(image));
		if (StandLinks.isOut(player)) {
			standsOut.add(player.getUUID());
		}
		grow(56L);
	}

	private void sampleWorldData(ServerLevel level, LevelImage image, HolderLookup.Provider registries) {
		if (overBudget || failed || state == State.CLOSED) return;
		CompoundTag attachments = Sampler.levelAttachments(level, this::leaves);
		if (attachments != null) {
			image.attachments = images.retain(TagBytes.of(attachments));
			grow(0);
		}
		SavedDataJournal.Storage storage = (SavedDataJournal.Storage) level.getDataStorage();
		Map<String, SavedDataJournal.Entry> entries = storage.jojo_ripples$historyEntries();
		Map<String, SavedData> cache = storage.jojo_ripples$historyCache();
		for (String name : List.copyOf(cache.keySet())) {
			if (!leaves(name)) {
				SavedDataJournal.Entry entry = entries.get(name);
				sampleSavedData(image, name, cache.get(name), entry != null ? entry.fetches : 0, registries);
			}
		}
	}

	private void sampleSavedData(LevelImage image, String name, @Nullable SavedData data, int fetches,
			HolderLookup.Provider registries) {
		if (overBudget || failed || state == State.CLOSED) return;
		TagBytes bytes = null;
		if (data != null) {
			CompoundTag saved = Sampler.savedData(name, data, registries);
			if (saved == null) {
				return;
			}
			bytes = images.retain(TagBytes.of(saved));
		}
		SavedImage sampled = new SavedImage(bytes, fetches);
		image.savedData.put(name, sampled);
		savedData++;
		grow(32L);
	}

	// ---- while open

	private void nearPlayer(LevelImage image, long chunk) {
		if (image.nearPlayers.add(chunk)) {
			grow(BYTES_PER_NEAR_CHUNK);
		}
	}

	/**
	 * A loaded chunk came into a player's view. Seen for the first time, it is sampled now with what stands in it: its
	 * state at first sight is what a rewind puts it back to.
	 */
	public void chunkWatched(ServerLevel level, long chunk) {
		if (!recording() || request.range() != WholeWorldRequest.Range.NEAR_PLAYERS) {
			return;
		}
		LevelImage image = levels.get(level.dimension());
		if (image == null || !image.nearPlayers.add(chunk)) {
			return;
		}
		grow(BYTES_PER_NEAR_CHUNK);
		LevelChunk loaded = LoadedChunks.find(level, chunk);
		if (loaded != null) {
			sampleChunk(image, loaded, true);
		}
		InMemoryEntities.forEachInChunk(level, chunk, entity -> {
			if (!ledger.created.contains(entity.getUUID())) {
				sampleEntity(entity);
			}
		});
		// the chunk caches which journals cover it
		BlockJournal.changed();
	}

	@Override
	protected void beforeFirstWrite(LevelChunk chunk) {
		// a chunk that reached the journal without a load event since the mark: its block entities are still the mark's
		LevelImage image = levels.get(chunk.getLevel().dimension());
		if (image != null && chunk.getLevel() instanceof ServerLevel) {
			try {
				sampleChunk(image, chunk, true);
			}
			catch (RuntimeException exception) {
				failSample(exception);
			}
		}
	}

	public void failSample(RuntimeException exception) {
		if (!failed) {
			failed = true;
			LOGGER.error("World history: sample failed for {}", id(), exception);
			runtime.sampleFailed(this);
		}
	}

	@Override
	public boolean recording() {
		return !failed && super.recording();
	}

	/** Until the chunk loads, the disk and the first queue displaced by another rewind are the mark's base. */
	public void displacedPatch(ResourceKey<Level> dimension, long pos, @Nullable ChunkPatch prior) {
		LevelImage image = levels.get(dimension);
		if (recording() && reaches(dimension, pos) && !image.beforePatch.containsKey(pos)) {
			image.beforePatch.put(pos, prior);
			image.unloadedChanged.add(pos);
			grow(32L + (prior == null ? 0L : prior.size()));
		}
	}

	public void beforePatch(ServerLevel level, LevelChunk chunk) {
		LevelImage image = levels.get(level.dimension());
		long pos = chunk.getPos().toLong();
		if (image != null && image.beforePatch.containsKey(pos)) {
			sampleChunk(image, chunk, true);
			forgetPatch(image, pos);
		}
	}

	public void forgetPatch(LevelImage image, long pos) {
		if (image.beforePatch.containsKey(pos)) {
			ChunkPatch prior = image.beforePatch.remove(pos);
			grow(-32L - (prior == null ? 0L : prior.size()));
		}
	}

	public void chunkLoaded(ServerLevel level, LevelChunk chunk) {
		LevelImage image = levels.get(level.dimension());
		if (image == null || !recording()) {
			return;
		}
		long pos = chunk.getPos().toLong();
		if (!storedDiscs.isEmpty()) {
			storedDiscs.entrySet().removeIf(entry -> {
				if (!entry.getKey().dimension().equals(level.dimension())
						|| new ChunkPos(entry.getKey().pos()).toLong() != pos) return false;
				grow(-discBytes(entry.getValue()));
				return true;
			});
		}
		if (image.seen.contains(pos)) {
			image.unloadedChanged.remove(pos);
			image.storedContainers.remove(pos);
		}
		else if (!ranged() || image.nearPlayers.contains(pos)) {
			// unloaded since the mark: what it holds now is what it held then
			sampleChunk(image, chunk, true);
		}
		forgetPatch(image, pos);
	}

	public void chunkUnloaded(ServerLevel level, LevelChunk chunk) {
		LevelImage image = levels.get(level.dimension());
		long pos = chunk.getPos().toLong();
		if (image == null || state != State.OPEN || !image.seen.contains(pos)) {
			return;
		}
		ChunkPage page = page(level.dimension(), pos);
		ChunkImage marked = image.chunks.get(pos);
		if (request.survivesRewinds() && ofSquare() && !StandHolders.get(runtime.server).standsByDisc().isEmpty()) {
			for (BlockPos at : chunk.getBlockEntitiesPos()) {
				storeDiscs(storedDiscs, GlobalPos.of(level.dimension(), at), BlockCopies.take(chunk, at, true));
			}
		}
		if ((page != null && !page.isEmpty()) || Sampler.differs(chunk, marked, level.registryAccess())) {
			image.unloadedChanged.add(pos);
			if (ofSquare()) {
				long[] containers = chunk.getBlockEntities().values().stream()
						.filter(block -> block instanceof Container || block instanceof CampfireBlockEntity)
						.mapToLong(block -> block.getBlockPos().asLong()).toArray();
				if (containers.length > 0) image.storedContainers.put(pos, containers);
			}
			if (marked != null) {
				marked.chunkUnloaded();
			}
			return;
		}
		// as at the mark: nothing to keep; if it loads again it is sampled again
		image.seen.remove(pos);
		if (marked != null) {
			image.chunks.remove(pos);
			blockEntities -= marked.blockEntities.size();
			marked.blockEntities.values().forEach(images::release);
			if (marked.attachments != null) images.release(marked.attachments);
			grow(-16L * marked.blockEntities.size());
		}
		if (page != null) {
			pages.get(level.dimension()).remove(pos);
		}
	}

	/**
	 * Somebody or something in a level is in another chunk now. If it came into the square, it goes back to where it is at
	 * this moment; a player goes back to the mark.
	 */
	public void chunkEntered(Entity entity) {
		if (!ofSquare() || rewinding || !recording()
				|| !reaches(entity.level().dimension(), entity.chunkPosition().toLong())) {
			return;
		}
		if (entity instanceof ServerPlayer player) {
			noteInSquare(player);
		}
		else if (!ledger.created.contains(entity.getUUID())) {
			sampleEntity(entity);
		}
	}

	private static long discBytes(Map<UUID, ResourceLocation> discs) {
		return 96L + 64L * discs.size();
	}

	private <K> void storeDiscs(Map<K, Map<UUID, ResourceLocation>> stored, K key, @Nullable CompoundTag saved) {
		if (saved == null) return;
		Map<UUID, ResourceLocation> discs = SingleStacks.discs(saved, runtime.server.registryAccess());
		if (!discs.isEmpty()) {
			Map<UUID, ResourceLocation> previous = stored.put(key, discs);
			grow(discBytes(discs) - (previous == null ? 0L : discBytes(previous)));
		}
	}

	public void entityJoined(Entity entity, boolean fromDisk) {
		if (entity instanceof Player) {
			chunkEntered(entity);
			return;
		}
		if (!recording() || !EntityImages.concerns(entity) || (rewinding && runtime.isOwnWork(entity))) {
			return;
		}
		UUID uuid = entity.getUUID();
		boolean followed = ledger.marked.containsKey(uuid) || ledger.created.contains(uuid);
		Map<UUID, ResourceLocation> carried = carriedDiscs.remove(uuid);
		if (carried != null) grow(-discBytes(carried));
		boolean changedLevels = ledger.betweenLevels.remove(uuid);
		if (!levels.containsKey(entity.level().dimension()) && !(ofSquare() && followed)) {
			return;
		}
		if (ranged() && !followed && !reaches(entity.level().dimension(), entity.chunkPosition().toLong())) {
			// out of reach and not followed: not this session's business, until a player sees its chunk
			return;
		}
		if (ledger.lastPlace.remove(uuid) != null) {
			grow(-EntityLedger.BYTES_PER_PLACE);
		}
		if (ledger.marked.containsKey(uuid)) {
			ledger.destroyed.remove(uuid);
			ledger.storedAsMarked.remove(uuid);
			updateKeptAttachments(uuid, null);
			EntityLedger.Living living = ledger.living.get(uuid);
			if (living != null) {
				living.isNow(entity);
			}
		}
		else if (ledger.created.contains(uuid)) {
			// came back from a chunk or changed levels
		}
		else if (fromDisk || EntityLedger.generated > 0 || changedLevels) {
			// stored since before the mark, or part of new terrain: what it is now is what it was at the mark. One from a
			// level that is not reached goes back to where it arrived
			sampleEntity(entity);
		}
		else if (ledger.created.add(uuid)) {
			grow(EntityLedger.BYTES_PER_CREATED);
		}
	}

	/** A creature goes on as another one: that one is followed as the old one was, and goes back wherever it is by then. */
	public void turned(UUID former, Entity into) {
		UUID uuid = into.getUUID();
		UUID atMark = ledger.turned.getOrDefault(former, former);
		if (!recording() || !EntityImages.concerns(into) || former.equals(uuid)
				|| !ledger.marked.containsKey(atMark) && !ledger.created.contains(former)) {
			return;
		}
		if (ledger.marked.containsKey(atMark) && !atMark.equals(uuid) && ledger.turned.put(uuid, atMark) == null) {
			grow(EntityLedger.BYTES_PER_CREATED);
		}
		if (!ledger.marked.containsKey(uuid) && ledger.created.add(uuid)) {
			grow(EntityLedger.BYTES_PER_CREATED);
		}
	}

	public void protectedEntityStored(UUID entity) {
		if (state == State.OPEN && ledger.marked.containsKey(entity)) {
			ledger.storedAsMarked.add(entity);
		}
	}

	public void entityLeft(Entity entity) {
		if (!recording() || entity instanceof Player || !EntityImages.concerns(entity)
				|| (rewinding && runtime.isOwnWork(entity))) {
			return;
		}
		Entity.RemovalReason reason = entity.getRemovalReason();
		UUID uuid = entity.getUUID();
		EntityImage marked = ledger.marked.get(uuid);
		if (marked != null) {
			CompoundTag kept = AttachmentHistory.sampleKeptEntityData(entity);
			updateKeptAttachments(uuid, kept != null ? TagBytes.of(kept) : null);
		}
		if (reason != null && reason.shouldDestroy()) {
			ledger.storedAsMarked.remove(uuid);
			if (ledger.created.remove(uuid)) {
				grow(-EntityLedger.BYTES_PER_CREATED);
				forgetPlace(uuid);
			}
			else if (marked != null) {
				ledger.destroyed.add(uuid);
				rememberPlace(entity);
				EntityLedger.Living living = ledger.living.get(uuid);
				if (living != null) {
					living.left(reason == Entity.RemovalReason.KILLED);
				}
			}
			return;
		}
		CompoundTag saved = marked != null && reason == null ? EntityImages.save(entity) : null;
		if (request.survivesRewinds() && ofSquare() && (marked != null || ledger.created.contains(uuid))
				&& reason != Entity.RemovalReason.CHANGED_DIMENSION) {
			storeDiscs(carriedDiscs, uuid, saved != null ? saved : EntityImages.save(entity));
		}
		if (marked == null) {
			if (ledger.created.contains(uuid)) {
				rememberPlace(entity);
			}
			else if (ofSquare() && reason == Entity.RemovalReason.CHANGED_DIMENSION) {
				ledger.betweenLevels.add(uuid);
			}
			return;
		}
		rememberPlace(entity);
		// out of sight with its chunk (no reason yet: the chunk stores it next): if it goes as it was at the mark, or is what
		// no rewind touches, the stored copy needs nothing from one
		CompoundTag comparable = saved != null ? AttachmentHistory.entitySnapshot(saved) : null;
		if (saved != null && (StandProofHistory.wasItself(saved, entity.registryAccess())
				|| EntityImages.same(marked, EntityImages.image(entity, comparable), comparable))) {
			ledger.storedAsMarked.add(uuid);
		}
		else {
			ledger.storedAsMarked.remove(uuid);
		}
	}

	private void updateKeptAttachments(UUID uuid, @Nullable TagBytes current) {
		TagBytes previous = current != null ? ledger.keptAttachments.put(uuid, images.retain(current))
				: ledger.keptAttachments.remove(uuid);
		if (previous != null) images.release(previous);
		grow((current != null ? EntityLedger.BYTES_PER_CREATED : 0L)
				- (previous != null ? EntityLedger.BYTES_PER_CREATED : 0L));
	}

	/** The other rewind took an entity off disk without a leave event. A replacement has already joined. */
	public void displacedEntity(UUID uuid, @Nullable EntityLedger.Place unseen, boolean replaced) {
		if (!recording()) return;
		if (unseen != null && ledger.displaced.putIfAbsent(uuid, unseen.stamp()) == null) {
			grow(EntityLedger.BYTES_PER_CREATED);
			if (replaced && ledger.created.add(uuid)) grow(EntityLedger.BYTES_PER_CREATED);
		}
		ledger.storedAsMarked.remove(uuid);
		if (!replaced) {
			if (ledger.marked.containsKey(uuid)) ledger.destroyed.add(uuid);
			if (ledger.created.remove(uuid)) {
				grow(-EntityLedger.BYTES_PER_CREATED);
				forgetPlace(uuid);
			}
		}
	}

	/** A displaced copy came out of storage before the return. From now on the ordinary ledger has its image. */
	public void staleCopy(Entity entity) {
		UUID uuid = entity.getUUID();
		Long stamp = ledger.displaced.get(uuid);
		if (stamp == null || stamp != EntityImages.stampOf(entity)) return;
		forgetDisplaced(uuid);
		boolean replaced = ledger.created.remove(uuid);
		if (replaced) grow(-EntityLedger.BYTES_PER_CREATED);
		sampleEntity(entity);
		if (!replaced) ledger.destroyed.add(uuid);
	}

	public void forgetDisplaced(UUID uuid) {
		if (ledger.displaced.remove(uuid) != null) grow(-EntityLedger.BYTES_PER_CREATED);
	}

	private void rememberPlace(Entity entity) {
		if ((ranged() || entity.getRemovalReason() == null || !entity.getRemovalReason().shouldDestroy())
				&& ledger.lastPlace.put(entity.getUUID(), new EntityLedger.Place(entity.level().dimension(),
						entity.chunkPosition().toLong(), EntityImages.stampOf(entity))) == null) {
			grow(EntityLedger.BYTES_PER_PLACE);
		}
	}

	private void forgetPlace(UUID uuid) {
		if (ledger.lastPlace.remove(uuid) != null) {
			grow(-EntityLedger.BYTES_PER_PLACE);
		}
	}

	/** Keep his pre-publication image. Only entering the square adds him to its reach. */
	public void displacedPlayer(UUID uuid, EntityImage image) {
		if (recording() && !players.containsKey(uuid)) {
			players.put(uuid, retain(image));
			grow(56L);
		}
	}

	/** A player who was offline at the mark: what he logs in with is what he was then, and so is what he rides. */
	public void playerLoggedIn(ServerPlayer player) {
		if (!recording() || players.containsKey(player.getUUID())) {
			return;
		}
		samplePlayer(player);
		// his mount was stored in his file and joined like a new entity a moment ago
		Entity root = player.getRootVehicle();
		if (root != player) {
			root.getSelfAndPassengers().forEach(ridden -> {
				if (!(ridden instanceof Player) && ledger.created.remove(ridden.getUUID())) {
					grow(-EntityLedger.BYTES_PER_CREATED);
					sampleEntity(ridden);
				}
			});
		}
	}

	public void savedDataFirstFetched(ServerLevel level, String name, @Nullable SavedData loaded, int fetches) {
		LevelImage image = levels.get(level.dimension());
		if (image != null && state == State.OPEN && HistorySettings.rewindSavedData() && !ofSquare()
				&& !image.savedData.containsKey(name) && !leaves(name)) {
			sampleSavedData(image, name, loaded, beforeThisFetch(fetches), level.registryAccess());
		}
	}

	public void savedDataCreated(ServerLevel level, String name, int fetches) {
		savedDataFirstFetched(level, name, null, fetches);
	}

	/** A name that was fetched for the first time after the mark is already fetched "since the mark". */
	private static int beforeThisFetch(int fetches) {
		return fetches - 1;
	}

	// ---- after this session's own rewind

	/** @param made the entities the rewind made anew */
	public void settleLedger(Set<UUID> settled, List<Entity> made) {
		for (UUID uuid : settled) {
			if (ledger.created.remove(uuid)) {
				grow(-EntityLedger.BYTES_PER_CREATED);
			}
			if (ledger.turned.remove(uuid) != null) {
				grow(-EntityLedger.BYTES_PER_CREATED);
			}
			ledger.destroyed.remove(uuid);
			forgetPlace(uuid);
		}
		for (Entity entity : made) {
			EntityLedger.Living living = ledger.living.get(entity.getUUID());
			if (living != null) {
				living.isNow(entity);
			}
		}
	}
}
