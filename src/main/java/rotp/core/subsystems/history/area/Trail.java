package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongPredicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaShape;
import rotp.core.subsystems.history.image.HistoryImagePool;
import rotp.core.subsystems.history.image.HistoryImagePool.SessionImageRefs;
import rotp.core.subsystems.history.journal.BlockJournal;
import rotp.core.subsystems.history.journal.ChunkPage;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Keeps the recent past of the places around the players somebody has asked for, see
 * {@link rotp.core.api.history.AreaHistory#remember}. Once a second, when everything else in a tick is over, all chunks
 * around such a player keep one more moment, so a place that lies in several chunks has moments in common.
 *
 * <p>It is one row that belongs to nobody: a write that takes a place back is one more change in it, and one can go back
 * again at once. Memory only. Server thread only.</p>
 */
final class Trail implements BlockJournal.Source {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** How often players are asked for, and how far apart the moments lie. */
	private static final int SECOND_TICKS = 20;
	/** Around a player where one moment takes longer than this they lie twice as far apart, and beyond the next four times. */
	private static final long SLOW_NANOS = 4_000_000L;
	private static final long VERY_SLOW_NANOS = 8_000_000L;
	/** Where it takes longer than this nothing is kept for a while. */
	private static final long TOO_SLOW_NANOS = 16_000_000L;
	private static final int REST_TICKS = 600;
	/** Kept beyond what was asked for: a plan is written some seconds after it was made. */
	private static final int SPARE_TICKS = 100;
	/** For everything that is kept, about. */
	private static final long MOST_BYTES = 128L << 20;
	/** About how many blocks are read in one go for chunks that are new. */
	private static final int NEW_BLOCKS_READ = 100;
	/**
	 * And of those that have reported nothing: a block that ticks may have changed all the same, as a furnace burns without
	 * a word. Where there are more of them they take turns.
	 */
	private static final int QUIET_MACHINES_READ = 64;
	private static final int QUIET_BLOCKS_READ = 16;

	private static final Map<ResourceLocation, AreaMemory.Need> NEEDS = new ConcurrentHashMap<>();
	private static final Set<ResourceLocation> FAILED_NEEDS = ConcurrentHashMap.newKeySet();

	/** Whether any chunk is remembered. Read by the hooks before anything else. */
	static volatile boolean remembering;

	/** A chunk of a place and the number of the moment it goes back to. */
	record Past(TrailChunk chunk, int number) {
		TrailMoment moment() {
			return chunk.moment(number);
		}
	}

	/** Somebody as they were at the end of a tick, in the trail's own count. */
	record Sighting(long tick, TrailMoment.Being being) {}

	/** A time between two looks: after the end of one tick and no later than the end of another, in the trail's own count. */
	record Span(long after, long until) implements Comparable<Span> {
		boolean meets(Span other) {
			return after < other.until && other.after < until;
		}

		@Override
		public int compareTo(Span other) {
			return until != other.until ? Long.compare(until, other.until) : Long.compare(after, other.after);
		}
	}

	/** Somebody around whom the past is kept. */
	private static final class Follower {
		/** The tick of each second that is theirs, so that not all players cost their time at once. */
		final int phase;
		AreaMemory memory;
		ResourceKey<Level> dimension;
		ChunkPos centre;
		private int beatTicks = SECOND_TICKS;
		private int beats;
		private final long[] lastNanos = new long[3];
		/** How many blocks around them hold something and tick, and how many hold something and do not. */
		private int machines;
		private int stores;
		private long restsUntil;
		private boolean tooMuch;

		Follower(int phase) {
			this.phase = phase;
		}

		void follow(ServerPlayer player, AreaMemory need) {
			memory = need;
			dimension = player.level().dimension();
			centre = player.chunkPosition();
		}

		/** One chunk more than a place around them can touch: who walks on has known the next one for some seconds. */
		int reachChunks() {
			return Mth.positiveCeilDiv(memory.radiusBlocks(), 16) + 1;
		}

		int keepTicks() {
			return memory.ticks() + SPARE_TICKS;
		}

		boolean covers(ResourceKey<Level> level, long chunk) {
			return dimension.equals(level)
					&& centre.getChessboardDistance(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) <= reachChunks();
		}

		List<ChunkPos> nearestFirst() {
			return ChunkPos.rangeClosed(centre, reachChunks())
					.sorted(Comparator.comparingInt((ChunkPos pos) -> pos.distanceSquared(centre))).toList();
		}

		boolean isDue(long tick) {
			return !isResting(tick) && (tick - phase) % beatTicks == 0;
		}

		boolean isResting(long tick) {
			return tick < restsUntil;
		}

		/** @param tooMuchThere whether that is the reason, and not a failure */
		void rest(long tick, boolean tooMuchThere) {
			restsUntil = tick + REST_TICKS;
			tooMuch = tooMuchThere;
			beatTicks = SECOND_TICKS;
			Arrays.fill(lastNanos, 0L);
		}

		/** Of so many blocks those whose turn it is, about as many as are read in one go. */
		LongPredicate turnOf(int blocks, int readInOneGo) {
			int turns = 1 + blocks / readInOneGo;
			int turn = beats % turns;
			return pos -> Long.remainderUnsigned(HashCommon.mix(pos), turns) == turn;
		}

		/** The quickest of the last few counts: a pause of the whole server is not theirs. */
		void took(long nanos, long tick) {
			lastNanos[beats++ % lastNanos.length] = nanos;
			long quickest = Arrays.stream(lastNanos).min().getAsLong();
			if (quickest > TOO_SLOW_NANOS) {
				rest(tick, true);
				return;
			}
			beatTicks = quickest > VERY_SLOW_NANOS ? 4 * SECOND_TICKS : quickest > SLOW_NANOS ? 2 * SECOND_TICKS : SECOND_TICKS;
		}
	}

	private final MinecraftServer server;
	/** The ticks of this server that are over. They go on where the game time stands still. */
	private long ticks;
	private final Map<UUID, Follower> followers = new LinkedHashMap<>();
	private final Map<ResourceKey<Level>, Long2ObjectMap<TrailChunk>> chunks = new HashMap<>();
	private final ComingsAndGoings comings = new ComingsAndGoings();
	private final HistoryImagePool pool = new HistoryImagePool();
	private SessionImageRefs images = pool.new SessionImageRefs(null);

	Trail(MinecraftServer server) {
		this.server = server;
	}

	static void register(ResourceLocation source, AreaMemory.Need need) {
		if (NEEDS.putIfAbsent(source, need) != null) {
			throw new IllegalStateException("The recent past is already asked for by " + source);
		}
	}

	// ---- the end of a tick

	/** Everything else that belongs to this tick has happened. */
	void tickOver() {
		ticks++;
		comings.tickOver();
		if (NEEDS.isEmpty()) {
			return;
		}
		try {
			if (ticks % SECOND_TICKS == 0) {
				askForPlayers();
			}
			for (Map.Entry<UUID, Follower> entry : followers.entrySet()) {
				ServerPlayer player = entry.getValue().isDue(ticks) ? server.getPlayerList().getPlayer(entry.getKey()) : null;
				if (player != null) {
					remember(entry.getValue(), player);
				}
			}
		}
		catch (RuntimeException exception) {
			LOGGER.error("Area history: the recent past could not be kept. What was known is forgotten; it begins anew in {} ticks",
					REST_TICKS, exception);
			forget();
			followers.values().forEach(follower -> follower.rest(ticks, false));
		}
	}

	private void askForPlayers() {
		Map<UUID, Follower> before = Map.copyOf(followers);
		followers.clear();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			AreaMemory need = needOf(player);
			if (need != null) {
				Follower known = before.get(player.getUUID());
				Follower follower = known != null ? known : new Follower(leastUsedPhase());
				follower.follow(player, need);
				followers.put(player.getUUID(), follower);
			}
		}
		letGo();
	}

	@Nullable
	private static AreaMemory needOf(ServerPlayer player) {
		AreaMemory all = null;
		for (Map.Entry<ResourceLocation, AreaMemory.Need> entry : NEEDS.entrySet()) {
			if (FAILED_NEEDS.contains(entry.getKey())) {
				continue;
			}
			try {
				AreaMemory need = entry.getValue().of(player);
				if (need != null) {
					all = all == null ? need : all.and(need);
				}
			}
			catch (RuntimeException exception) {
				FAILED_NEEDS.add(entry.getKey());
				LOGGER.error("Area history: {} could not say whose recent past it needs and is not asked again", entry.getKey(),
						exception);
			}
		}
		return all;
	}

	private int leastUsedPhase() {
		int best = 0;
		long fewest = Long.MAX_VALUE;
		for (int ahead = 1; ahead <= SECOND_TICKS; ahead++) {
			int phase = (int) ((ticks + ahead) % SECOND_TICKS);
			long users = followers.values().stream().filter(follower -> follower.phase == phase).count();
			if (users < fewest) {
				fewest = users;
				best = phase;
			}
		}
		return best;
	}

	/** Forgets the chunks nobody is near any more. */
	private void letGo() {
		boolean changed = false;
		for (Iterator<Map.Entry<ResourceKey<Level>, Long2ObjectMap<TrailChunk>>> levels = chunks.entrySet().iterator();
				levels.hasNext(); ) {
			Map.Entry<ResourceKey<Level>, Long2ObjectMap<TrailChunk>> level = levels.next();
			for (Iterator<Long2ObjectMap.Entry<TrailChunk>> known = level.getValue().long2ObjectEntrySet().iterator();
					known.hasNext(); ) {
				Long2ObjectMap.Entry<TrailChunk> chunk = known.next();
				int keep = 0;
				for (Follower follower : followers.values()) {
					if (!follower.isResting(ticks) && follower.covers(level.getKey(), chunk.getLongKey())) {
						keep = Math.max(keep, follower.keepTicks());
					}
				}
				chunk.getValue().keepTicks = keep;
				if (keep == 0) {
					chunk.getValue().free();
					known.remove();
					changed = true;
				}
			}
			if (level.getValue().isEmpty()) {
				levels.remove();
			}
		}
		if (changed) {
			coverChanged();
		}
		comings.forgetBefore(all().mapToLong(TrailChunk::oldestTick).min().orElse(Long.MAX_VALUE));
	}

	private Stream<TrailChunk> all() {
		return chunks.values().stream().flatMap(level -> level.values().stream());
	}

	private void remember(Follower follower, ServerPlayer player) {
		long start = System.nanoTime();
		ServerLevel level = player.serverLevel();
		follower.follow(player, follower.memory);
		Long2ObjectMap<TrailChunk> known = chunks.computeIfAbsent(level.dimension(), key -> new Long2ObjectOpenHashMap<>());
		LongPredicate machines = follower.turnOf(follower.machines, QUIET_MACHINES_READ);
		LongPredicate stores = follower.turnOf(follower.stores, QUIET_BLOCKS_READ);
		Collection<BlockEventData> events = DueTicks.events(level);
		follower.machines = 0;
		follower.stores = 0;
		int newRead = 0;
		boolean changed = false;
		for (ChunkPos pos : follower.nearestFirst()) {
			LevelChunk loaded = level.getChunkSource().getChunkNow(pos.x, pos.z);
			TrailChunk chunk = known.get(pos.toLong());
			if (chunk != null && chunk.chunk != loaded) {
				chunk.free();
				known.remove(pos.toLong());
				chunk = null;
				changed = true;
			}
			if (chunk == null) {
				int toRead = loaded != null && level.areEntitiesLoaded(pos.toLong()) ? loaded.getBlockEntitiesPos().size() : -1;
				if (toRead < 0 || newRead > 0 && newRead + toRead > NEW_BLOCKS_READ) {
					continue;
				}
				newRead += toRead;
				chunk = new TrailChunk(loaded, images);
				known.put(pos.toLong(), chunk);
				changed = true;
			}
			chunk.keepTicks = Math.max(chunk.keepTicks, follower.keepTicks());
			// another player beside them may have had their beat in this very tick
			if (chunk.newestTick() < ticks) {
				chunk.remember(ticks, machines, stores, events);
			}
			follower.machines += chunk.machines();
			follower.stores += chunk.stores();
		}
		if (changed) {
			coverChanged();
		}
		follower.took(System.nanoTime() - start, ticks);
		if (!keepWithinMemory()) {
			followers.values().forEach(other -> other.rest(ticks, true));
		}
		if (follower.isResting(ticks)) {
			LOGGER.warn("Area history: so much lives and changes around {} that the recent past there is not kept; it is tried"
					+ " again in {} ticks", player.getGameProfile().getName(), REST_TICKS);
			letGo();
		}
	}

	/** @return false if not even a single moment of everything fits */
	private boolean keepWithinMemory() {
		while (pool.ownBytes() + comings.bytes() + all().mapToLong(TrailChunk::bytes).sum() > MOST_BYTES) {
			long oldest = all().filter(chunk -> chunk.momentCount() > 1).mapToLong(TrailChunk::oldestTick).min().orElse(-1L);
			if (oldest < 0L) {
				return false;
			}
			// in every chunk, or a place across two of them would keep moments that are of no use
			for (TrailChunk chunk : all().toList()) {
				if (chunk.oldestTick() <= oldest) {
					chunk.dropOldest();
				}
			}
		}
		return true;
	}

	private void coverChanged() {
		remembering = all().findAny().isPresent();
		if (remembering) {
			// also makes every chunk look its journals up again
			BlockJournal.add(this);
		}
		else {
			BlockJournal.remove(this);
		}
	}

	/** Nobody can go back to anything before now. */
	void forget() {
		if (chunks.isEmpty()) {
			return;
		}
		chunks.clear();
		comings.clear();
		images.close();
		images = pool.new SessionImageRefs(null);
		coverChanged();
	}

	/** The server stops. */
	void stop(boolean strict) {
		followers.clear();
		forget();
		pool.finish(strict, LOGGER::error);
	}

	// ---- what the hooks report

	@Nullable
	private TrailChunk find(ResourceKey<Level> dimension, long chunk) {
		Long2ObjectMap<TrailChunk> known = chunks.get(dimension);
		return known != null ? known.get(chunk) : null;
	}

	void contentsChanged(ResourceKey<Level> dimension, BlockPos pos) {
		TrailChunk chunk = find(dimension, ChunkPos.asLong(pos));
		if (chunk != null) {
			chunk.contentsChanged(pos);
		}
	}

	/** @param ownWork whether the history put it there */
	void entityJoined(Entity entity, boolean fromDisk, boolean ownWork) {
		comings.joined(tickInProgress(), entity, fromDisk, ownWork, chunk -> find(entity.level().dimension(), chunk) != null);
	}

	void entityLeft(Entity entity) {
		comings.left(tickInProgress(), entity, chunk -> find(entity.level().dimension(), chunk) != null);
	}

	void dropped(Entity from, Collection<ItemEntity> items) {
		comings.dropped(from, items);
	}

	void turned(Entity from, Entity into) {
		if (find(from.level().dimension(), ChunkPos.asLong(TrailMoment.standsAt(from))) != null) {
			comings.turned(tickInProgress(), from, into);
		}
	}

	void wentIntoHive(ResourceKey<Level> dimension, BlockPos hive, Entity bee, CustomData data) {
		if (find(dimension, ChunkPos.asLong(hive)) != null) {
			comings.wentIntoHive(tickInProgress(), dimension, hive, bee, data);
		}
	}

	void cameOutOfHive(ResourceKey<Level> dimension, BlockPos hive, Entity bee, CustomData data) {
		if (find(dimension, ChunkPos.asLong(hive)) != null) {
			comings.cameOutOfHive(tickInProgress(), dimension, hive, bee, data);
		}
	}

	void exchanged(ServerPlayer player, List<ItemStack> got, List<ItemStack> given) {
		comings.exchanged(tickInProgress(), player, got, given);
	}

	void placed(ServerPlayer player, List<BlockPos> blocks) {
		for (BlockPos pos : blocks) {
			if (find(player.level().dimension(), ChunkPos.asLong(pos)) != null) {
				comings.placed(tickInProgress(), player, pos);
			}
		}
	}

	@Override
	public boolean recording() {
		return true;
	}

	@Override
	public boolean covers(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
		return find(dimension, ChunkPos.asLong(chunkX, chunkZ)) != null;
	}

	@Override
	@Nullable
	public ChunkPage page(ResourceKey<Level> dimension, long chunk) {
		TrailChunk known = find(dimension, chunk);
		return known != null ? known.changed() : null;
	}

	@Override
	public ChunkPage createPage(LevelChunk chunk) {
		// asked only where page() has nothing, and that is nowhere this covers
		return new ChunkPage();
	}

	@Override
	public void onRecorded() {}

	// ---- looking back

	/** The number the moment at the end of the present tick will have. */
	long tickInProgress() {
		return ticks + 1L;
	}

	/** The chunks of a place; null while one of them is not remembered as it is loaded now. */
	@Nullable
	private List<TrailChunk> placeOf(ServerLevel level, AreaShape shape) {
		if (!chunks.containsKey(level.dimension())) {
			return null;
		}
		List<TrailChunk> place = new ArrayList<>();
		for (ChunkPos pos : shape.chunks()) {
			TrailChunk chunk = find(level.dimension(), pos.toLong());
			if (chunk == null || chunk.chunk != level.getChunkSource().getChunkNow(pos.x, pos.z)) {
				return null;
			}
			place.add(chunk);
		}
		return place;
	}

	private static boolean isKnown(List<TrailChunk> place, long tick) {
		return place.stream().allMatch(chunk -> chunk.numberOf(tick) >= 0);
	}

	/** The tick of the first moment that is known of a whole place, or below zero. */
	long firstMoment(ServerLevel level, AreaShape shape) {
		List<TrailChunk> place = placeOf(level, shape);
		if (place != null) {
			TrailChunk any = place.getFirst();
			for (int number = 0; number < any.momentCount(); number++) {
				if (isKnown(place, any.moment(number).tick)) {
					return any.moment(number).tick;
				}
			}
		}
		return -1L;
	}

	/** The tick of the last moment at or before a tick that is known of a whole place, or below zero. */
	long lastMoment(ServerLevel level, AreaShape shape, long tick) {
		List<TrailChunk> place = placeOf(level, shape);
		if (place != null) {
			TrailChunk any = place.getFirst();
			for (int number = any.momentCount() - 1; number >= 0; number--) {
				long candidate = any.moment(number).tick;
				if (candidate <= tick && isKnown(place, candidate)) {
					return candidate;
				}
			}
		}
		return -1L;
	}

	/** A place at the moment of this tick; null if it is not known any more. */
	@Nullable
	List<Past> at(ServerLevel level, AreaShape shape, long tick) {
		List<TrailChunk> place = placeOf(level, shape);
		return place != null && isKnown(place, tick)
				? place.stream().map(chunk -> new Past(chunk, chunk.numberOf(tick))).toList() : null;
	}

	/** What happened to creatures and things. */
	ComingsAndGoings comings() {
		return comings;
	}

	/**
	 * The players of a level, or its creatures and things, as they were seen at the end of a tick and since, each in the
	 * order of time. Who was in no remembered chunk at a moment was not seen then.
	 */
	Map<UUID, List<Sighting>> seenSince(ServerLevel level, long tick, boolean players) {
		Map<UUID, List<Sighting>> seen = new HashMap<>();
		Long2ObjectMap<TrailChunk> known = chunks.get(level.dimension());
		if (known == null) {
			return seen;
		}
		for (TrailChunk chunk : known.values()) {
			for (int number = chunk.momentCount() - 1; number >= 0 && chunk.moment(number).tick >= tick; number--) {
				TrailMoment moment = chunk.moment(number);
				for (TrailMoment.Being being : moment.beings) {
					if (being.isPlayer() == players) {
						seen.computeIfAbsent(being.uuid(), uuid -> new ArrayList<>()).add(new Sighting(moment.tick, being));
					}
				}
			}
		}
		seen.values().forEach(sightings -> sightings.sort(Comparator.comparingLong(Sighting::tick)));
		return seen;
	}

	/** Whether nothing is kept around there because it took too long. */
	boolean isTooMuch(ServerLevel level, AreaShape shape) {
		return followers.values().stream().anyMatch(follower -> follower.tooMuch && follower.isResting(ticks)
				&& follower.covers(level.dimension(), ChunkPos.asLong(shape.centre())));
	}
}
