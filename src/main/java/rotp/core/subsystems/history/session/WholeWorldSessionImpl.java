package rotp.core.subsystems.history.session;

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
import rotp.core.api.history.HistoryUsage;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.apply.WholeWorldRewind;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.SavedImage;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.journal.SavedDataJournal;
import rotp.core.subsystems.history.world.InMemoryEntities;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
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

	private final WholeWorldRequest request;
	public final Map<ResourceKey<Level>, LevelImage> levels = new HashMap<>();
	public final EntityLedger ledger = new EntityLedger();
	public final Map<UUID, EntityImage> players = new HashMap<>();
	/** Users, players and others, whose Stand was out at the mark. */
	public final Set<UUID> standsOut = new HashSet<>();
	public final Map<ResourceLocation, CompoundTag> participantData = new LinkedHashMap<>();
	/**
	 * Set while this session's own rewind runs: the entities that rewind takes out and puts in are no change since the
	 * mark. What other code creates or destroys meanwhile still is.
	 */
	public boolean rewinding;
	private int blockEntities;
	private int savedData;

	public WholeWorldSessionImpl(HistoryRuntime runtime, WholeWorldRequest request) {
		super(runtime, request.source(), request.owner(), State.OPENING);
		this.request = request;
	}

	public WholeWorldRequest request() {
		return request;
	}

	/** Whether a rewind of this session reaches only chunks a player has had in his view. */
	public boolean ranged() {
		return request.range() == WholeWorldRequest.Range.NEAR_PLAYERS;
	}

	@Override
	public boolean reaches(ResourceKey<Level> dimension, ChunkPos chunk) {
		return reaches(dimension, chunk.toLong());
	}

	public boolean reaches(ResourceKey<Level> dimension, long chunk) {
		LevelImage image = levels.get(dimension);
		return image != null && (!ranged() || image.nearPlayers.contains(chunk));
	}

	// The journal and the samples take every loaded chunk whatever the range: a chunk that comes into a player's view
	// later must still have its state at the mark to go back to.
	@Override
	public boolean covers(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
		return levels.containsKey(dimension);
	}

	@Override
	protected boolean overLimit() {
		return runtime.wholeWorldBytes() > HistorySettings.maxMemoryBytes();
	}

	@Override
	public HistoryUsage usage() {
		int chunks = 0;
		for (LevelImage image : levels.values()) {
			chunks += image.seen.size();
		}
		return new HistoryUsage(bytes, journalledBlocks, ledger.marked.size(), blockEntities, players.size(), chunks,
				savedData);
	}

	@Override
	public RewindTransaction prepareRewind(RewindRequest rewind) {
		return WholeWorldRewind.stage(runtime, this, rewind);
	}

	@Override
	protected void free() {
		levels.clear();
		ledger.clear();
		players.clear();
		standsOut.clear();
		participantData.clear();
		blockEntities = 0;
		savedData = 0;
	}

	/** Whether a saved data name or a level attachment id is left alone by this session. */
	public boolean leaves(String name) {
		return HistorySettings.matches(HistorySettings.BUILT_IN_SAVED_DATA_DENY, name)
				|| HistorySettings.matches(HistorySettings.savedDataDenyList(), name)
				|| HistorySettings.matches(request.keptSavedData(), name)
				|| runtime.isHeldSavedData(name);
	}

	// ---- the mark

	/** Takes the mark's sample. The tick has ended: every level has finished it. */
	public void sample(MinecraftServer server) {
		HolderLookup.Provider registries = server.registryAccess();
		boolean worldData = HistorySettings.rewindSavedData();
		for (ServerLevel level : server.getAllLevels()) {
			LevelImage image = new LevelImage();
			levels.put(level.dimension(), image);
			image.gameTime = level.getGameTime();
			image.dayTime = level.getDayTime();
			if (level.getLevelData() instanceof ServerLevelData data && !(data instanceof DerivedLevelData)) {
				image.weather = new LevelImage.Weather(data.getClearWeatherTime(), data.getRainTime(),
						data.getThunderTime(), data.isRaining(), data.isThundering());
			}
			LoadedChunks.forEach(level, chunk -> sampleChunk(image, chunk, registries));
			InMemoryEntities.forEach(level, this::sampleEntity);
			if (worldData) {
				sampleWorldData(level, image, registries);
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			samplePlayer(player);
			if (ranged()) {
				LevelImage image = levels.get(player.level().dimension());
				if (image != null) {
					player.getChunkTrackingView().forEach(chunk -> nearPlayer(image, chunk.toLong()));
				}
			}
		}
		markGameTime = server.overworld().getGameTime();
		for (HistoryParticipant participant : HistoryParticipants.all()) {
			try {
				CompoundTag captured = participant.captureAtMark(server, this);
				if (captured != null) {
					participantData.put(participant.id(), captured);
					grow(TagBytes.of(captured).size());
				}
			}
			catch (RuntimeException exception) {
				LOGGER.error("World history: participant {} failed at the mark", participant.id(), exception);
			}
		}
		state = State.OPEN;
	}

	private void sampleChunk(LevelImage image, LevelChunk chunk, HolderLookup.Provider registries) {
		long pos = chunk.getPos().toLong();
		if (!image.seen.add(pos)) {
			return;
		}
		ChunkImage sampled = Sampler.chunk(chunk, registries);
		if (!sampled.isEmpty()) {
			image.chunks.put(pos, sampled);
			blockEntities += sampled.blockEntities.size();
			grow(sampled.size());
		}
	}

	private void sampleEntity(Entity entity) {
		if (entity.isRemoved() || !EntityImages.concerns(entity) || ledger.marked.containsKey(entity.getUUID())) {
			return;
		}
		EntityImage image = EntityImages.image(entity);
		if (image != null) {
			ledger.marked.put(entity.getUUID(), image);
			if (entity instanceof LivingEntity living && StandLinks.isOut(living)) {
				standsOut.add(entity.getUUID());
			}
			grow(image.size());
		}
	}

	private void samplePlayer(ServerPlayer player) {
		if (players.containsKey(player.getUUID())) {
			return;
		}
		EntityImage image = EntityImages.image(player, EntityImages.savePlayer(player));
		players.put(player.getUUID(), image);
		if (StandLinks.isOut(player)) {
			standsOut.add(player.getUUID());
		}
		grow(image.size());
	}

	private void sampleWorldData(ServerLevel level, LevelImage image, HolderLookup.Provider registries) {
		CompoundTag attachments = Sampler.levelAttachments(level);
		if (attachments != null) {
			image.attachments = TagBytes.of(attachments);
			grow(image.attachments.size());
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
		TagBytes bytes = null;
		if (data != null) {
			CompoundTag saved = Sampler.savedData(name, data, registries);
			if (saved == null) {
				return;
			}
			bytes = TagBytes.of(saved);
		}
		SavedImage sampled = new SavedImage(bytes, fetches);
		image.savedData.put(name, sampled);
		savedData++;
		grow(sampled.size() + 32L);
	}

	// ---- while open

	private void nearPlayer(LevelImage image, long chunk) {
		if (image.nearPlayers.add(chunk)) {
			grow(BYTES_PER_NEAR_CHUNK);
		}
	}

	/** A loaded chunk came into a player's view. */
	public void chunkWatched(ServerLevel level, long chunk) {
		if (state != State.OPEN || !ranged()) {
			return;
		}
		LevelImage image = levels.get(level.dimension());
		if (image != null) {
			nearPlayer(image, chunk);
		}
	}

	@Override
	protected void beforeFirstWrite(LevelChunk chunk) {
		// a chunk that reached the journal without a load event since the mark: its block entities are still the mark's
		LevelImage image = levels.get(chunk.getLevel().dimension());
		if (image != null && chunk.getLevel() instanceof ServerLevel level) {
			sampleChunk(image, chunk, level.registryAccess());
		}
	}

	public void chunkLoaded(ServerLevel level, LevelChunk chunk) {
		LevelImage image = levels.get(level.dimension());
		if (image == null || state != State.OPEN) {
			return;
		}
		long pos = chunk.getPos().toLong();
		if (image.seen.contains(pos)) {
			image.unloadedChanged.remove(pos);
		}
		else {
			// unloaded since the mark: what it holds now is what it held then
			sampleChunk(image, chunk, level.registryAccess());
		}
	}

	public void chunkUnloaded(ServerLevel level, LevelChunk chunk) {
		LevelImage image = levels.get(level.dimension());
		long pos = chunk.getPos().toLong();
		if (image == null || state != State.OPEN || !image.seen.contains(pos)) {
			return;
		}
		ChunkPage page = page(level.dimension(), pos);
		ChunkImage marked = image.chunks.get(pos);
		if ((page != null && !page.isEmpty()) || Sampler.differs(chunk, marked, level.registryAccess())) {
			image.unloadedChanged.add(pos);
			return;
		}
		// as at the mark: nothing to keep; if it loads again it is sampled again
		image.seen.remove(pos);
		if (marked != null) {
			image.chunks.remove(pos);
			blockEntities -= marked.blockEntities.size();
			grow(-marked.size());
		}
		if (page != null) {
			pages.get(level.dimension()).remove(pos);
		}
	}

	public void entityJoined(Entity entity, boolean fromDisk) {
		if (state != State.OPEN || entity instanceof Player || !EntityImages.concerns(entity)
				|| (rewinding && runtime.isOwnWork(entity)) || !levels.containsKey(entity.level().dimension())) {
			return;
		}
		UUID uuid = entity.getUUID();
		if (ledger.lastPlace.remove(uuid) != null) {
			grow(-EntityLedger.BYTES_PER_PLACE);
		}
		if (ledger.marked.containsKey(uuid)) {
			ledger.destroyed.remove(uuid);
			ledger.storedAsMarked.remove(uuid);
		}
		else if (ledger.created.contains(uuid)) {
			// came back from a chunk or changed levels
		}
		else if (fromDisk || EntityLedger.generated > 0) {
			// stored since before the mark, or part of new terrain: what it is now is what it was at the mark
			sampleEntity(entity);
		}
		else if (ledger.created.add(uuid)) {
			grow(EntityLedger.BYTES_PER_CREATED);
		}
	}

	public void entityLeft(Entity entity) {
		if (state != State.OPEN || entity instanceof Player || !EntityImages.concerns(entity)
				|| (rewinding && runtime.isOwnWork(entity))) {
			return;
		}
		Entity.RemovalReason reason = entity.getRemovalReason();
		UUID uuid = entity.getUUID();
		if (reason != null && reason.shouldDestroy()) {
			ledger.storedAsMarked.remove(uuid);
			if (ledger.created.remove(uuid)) {
				grow(-EntityLedger.BYTES_PER_CREATED);
				forgetPlace(uuid);
			}
			else if (ledger.marked.containsKey(uuid)) {
				ledger.destroyed.add(uuid);
				rememberPlace(entity);
			}
			return;
		}
		EntityImage marked = ledger.marked.get(uuid);
		if (marked == null) {
			if (ledger.created.contains(uuid)) {
				rememberPlace(entity);
			}
			return;
		}
		rememberPlace(entity);
		// out of sight with its chunk (no reason yet: the chunk stores it next): if it goes as it was at the mark, the
		// stored copy needs nothing from a rewind
		CompoundTag saved = reason == null ? EntityImages.save(entity) : null;
		if (saved != null && EntityImages.same(marked, EntityImages.image(entity, saved), saved)) {
			ledger.storedAsMarked.add(uuid);
		}
		else {
			ledger.storedAsMarked.remove(uuid);
		}
	}

	// only a rewind with a range asks where an entity it cannot see was
	private void rememberPlace(Entity entity) {
		if (ranged() && ledger.lastPlace.put(entity.getUUID(),
				new EntityLedger.Place(entity.level().dimension(), entity.chunkPosition().toLong())) == null) {
			grow(EntityLedger.BYTES_PER_PLACE);
		}
	}

	private void forgetPlace(UUID uuid) {
		if (ledger.lastPlace.remove(uuid) != null) {
			grow(-EntityLedger.BYTES_PER_PLACE);
		}
	}

	/** A player who was offline at the mark: what he logs in with is what he was then, and so is what he rides. */
	public void playerLoggedIn(ServerPlayer player) {
		if (state != State.OPEN || players.containsKey(player.getUUID())) {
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
		if (image != null && state == State.OPEN && HistorySettings.rewindSavedData() && !image.savedData.containsKey(name)
				&& !leaves(name)) {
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

	/** Drops a chunk's page: the chunk is at the mark again, or a pending patch will put it there. */
	public void dropPage(ResourceKey<Level> dimension, long chunk) {
		var ofLevel = pages.get(dimension);
		ChunkPage page = ofLevel != null ? ofLevel.remove(chunk) : null;
		if (page != null) {
			forgetRecords(page.size());
		}
	}

	public void settleLedger(Set<UUID> settled) {
		for (UUID uuid : settled) {
			if (ledger.created.remove(uuid)) {
				grow(-EntityLedger.BYTES_PER_CREATED);
			}
			ledger.destroyed.remove(uuid);
			forgetPlace(uuid);
		}
	}
}
