package rotp.core.subsystems.history.pending;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What committed whole-world rewinds still owe the parts of the world that were not in memory: a patch for each
 * unloaded chunk, in its level's store; and, in the Overworld's store, the entities whose copies in unloaded chunks
 * must not come back, and the saved data of the players who were offline. Saved with the world.
 */
public final class PendingStore extends SavedData {
	public static final String NAME = "rotp_history_pending";
	private static final String ITEMS_BACK = "itemsBack";
	private static final SavedData.Factory<PendingStore> FACTORY = new SavedData.Factory<>(PendingStore::new, PendingStore::load);

	/** Whether any level of the running server holds one. Read by the event handlers before they look a store up. */
	public static volatile boolean anyPatch;
	public static volatile boolean anyTombstone;
	public static volatile boolean anyPlayer;

	/**
	 * A copy of an entity that must not load: every copy but the one stamped with this rewind.
	 *
	 * @param itemsBack stamps in pairs, each from the first up to and without the second: the entity has got back the items
	 *                  proof against Stands that stored copies stamped so still show
	 */
	public record Tombstone(long epoch, int copies, long[] itemsBack) {
		private static final long[] NONE = {};

		private static Tombstone after(@Nullable Tombstone prior, long epoch) {
			return prior != null ? new Tombstone(epoch, Math.incrementExact(prior.copies), prior.itemsBack)
					: new Tombstone(epoch, 1, NONE);
		}

		private boolean hasItemsBack(long stamp) {
			for (int pair = 0; pair + 1 < itemsBack.length; pair += 2) {
				if (stamp >= itemsBack[pair] && stamp < itemsBack[pair + 1]) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * The most entities whose stale copies the store waits for. A rewind leaves an entity it cannot see as it is once
	 * the store is full: dropping a record to make room would let its copy come back as a second entity.
	 */
	public static final int MAX_TOMBSTONES = 65_536;
	private static int tombstoneCap = MAX_TOMBSTONES;

	private Long2ObjectOpenHashMap<ChunkPatch> patches = new Long2ObjectOpenHashMap<>();
	private Map<UUID, Tombstone> tombstones = new LinkedHashMap<>();
	private Map<UUID, EntityImage> players = new LinkedHashMap<>();
	private long nextSequence = 1L;
	private long epoch;
	private long patchBytes;

	public static PendingStore of(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
	}

	@Nullable
	public static PendingStore existing(ServerLevel level) {
		return level.getDataStorage().get(FACTORY, NAME);
	}

	/** The Overworld's store, which also holds what belongs to no level. */
	public static PendingStore global(MinecraftServer server) {
		return of(server.overworld());
	}

	@Nullable
	public static PendingStore existingGlobal(MinecraftServer server) {
		return existing(server.overworld());
	}

	public static void refreshFlags(MinecraftServer server) {
		boolean patch = false;
		for (ServerLevel level : server.getAllLevels()) {
			PendingStore store = existing(level);
			patch |= store != null && !store.patches.isEmpty();
		}
		PendingStore global = existingGlobal(server);
		anyPatch = patch;
		anyTombstone = global != null && !global.tombstones.isEmpty();
		anyPlayer = global != null && !global.players.isEmpty();
	}

	public static void clearFlags() {
		anyPatch = false;
		anyTombstone = false;
		anyPlayer = false;
	}

	public long nextEpoch() {
		setDirty();
		return ++epoch;
	}

	public long nextSequence() {
		setDirty();
		return nextSequence++;
	}

	/**
	 * A rewind prepares the complete contents of every affected queue inside its journal entry. Copy only the
	 * indexes that change. A new patch can absorb an old patch, never the other way around. Until publication
	 * the store, its sequence numbers and the load hooks still see the previous queues.
	 */
	public final class Publication {
		private long preparedEpoch = epoch;
		private long sequence = nextSequence;
		private long bytes = patchBytes;
		@Nullable private Long2ObjectOpenHashMap<ChunkPatch> preparedPatches;
		@Nullable private Map<UUID, Tombstone> preparedTombstones;
		@Nullable private Map<UUID, EntityImage> preparedPlayers;

		private Publication() {}

		public long reserveEpoch() {
			preparedEpoch = Math.incrementExact(preparedEpoch);
			return preparedEpoch;
		}

		public long reserveSequence() {
			long reserved = sequence;
			sequence = Math.incrementExact(sequence);
			return reserved;
		}

		public void patch(long chunk, ChunkPatch fresh) {
			replace(chunk, fresh, preparedPatches != null ? preparedPatches.get(chunk) : patches.get(chunk));
		}

		/** A survivor can return to a point later than the pending write. Only inherit what it leaves alone. */
		public void replace(long chunk, ChunkPatch fresh, @Nullable ChunkPatch inherit) {
			if (preparedPatches == null) {
				preparedPatches = patches.clone();
			}
			ChunkPatch older = preparedPatches.remove(chunk);
			if (older != null) bytes -= older.size();
			if (inherit != null) fresh.fillFrom(inherit);
			if (!fresh.isEmpty()) {
				preparedPatches.put(chunk, fresh);
				bytes += fresh.size();
			}
		}

		public void tombstone(UUID uuid) {
			if (preparedTombstones == null) {
				preparedTombstones = new LinkedHashMap<>(tombstones);
			}
			Tombstone prior = preparedTombstones.remove(uuid);
			preparedTombstones.put(uuid, Tombstone.after(prior, preparedEpoch));
		}

		/**
		 * An entity this rewind made carries its number. A record an earlier rewind left for the same entity still waits
		 * for copies older than both, and has to let the new number through.
		 */
		public void renew(UUID uuid) {
			Tombstone prior = (preparedTombstones != null ? preparedTombstones : tombstones).get(uuid);
			if (prior == null || prior.epoch() == preparedEpoch) {
				return;
			}
			if (preparedTombstones == null) {
				preparedTombstones = new LinkedHashMap<>(tombstones);
			}
			preparedTombstones.put(uuid, new Tombstone(preparedEpoch, prior.copies(), prior.itemsBack()));
		}

		/** The copy that was on disk at a surviving mark has not loaded yet. It is current again. */
		public void reinstate(UUID uuid, long stamp) {
			if (preparedTombstones == null) preparedTombstones = new LinkedHashMap<>(tombstones);
			Tombstone prior = preparedTombstones.remove(uuid);
			if (prior != null && prior.copies() > 1) {
				preparedTombstones.put(uuid, new Tombstone(stamp, prior.copies() - 1, prior.itemsBack()));
			}
		}

		public void player(UUID uuid, EntityImage image) {
			if (preparedPlayers == null) {
				preparedPlayers = new LinkedHashMap<>(players);
			}
			// A corrupt image must fail here, not when the world saves a committed queue.
			image.data().decode();
			preparedPlayers.put(uuid, image);
		}

		/** No decoding, callbacks, merging or storage lookups during publication. */
		public void publish() {
			epoch = preparedEpoch;
			if (preparedPatches != null) {
				nextSequence = sequence;
				patchBytes = bytes;
				patches = preparedPatches;
				if (!patches.isEmpty()) anyPatch = true;
			}
			if (preparedTombstones != null) {
				tombstones = preparedTombstones;
				anyTombstone = true;
			}
			if (preparedPlayers != null) {
				players = preparedPlayers;
				anyPlayer = true;
			}
		}
	}

	public Publication preparePublication() {
		setDirty();
		return new Publication();
	}

	@Nullable
	public ChunkPatch patch(long chunk) {
		return patches.get(chunk);
	}

	public int patchCount() {
		return patches.size();
	}

	public long patchBytes() {
		return patchBytes;
	}

	public void putPatch(long chunk, ChunkPatch patch) {
		ChunkPatch older = patches.put(chunk, patch);
		if (older != null) {
			patchBytes -= older.size();
			patch.fillFrom(older);
		}
		patchBytes += patch.size();
		anyPatch = true;
		setDirty();
	}

	public void removePatch(long chunk) {
		ChunkPatch removed = patches.remove(chunk);
		if (removed != null) {
			patchBytes -= removed.size();
			setDirty();
		}
	}

	/** Among the chunks the test accepts, the chunk of the patch that has waited longest; null if there is none. */
	@Nullable
	public ChunkPos oldestPatch(LongPredicate chunks) {
		long oldest = Long.MAX_VALUE;
		ChunkPos pos = null;
		for (Long2ObjectMap.Entry<ChunkPatch> entry : patches.long2ObjectEntrySet()) {
			if (entry.getValue().sequence < oldest && chunks.test(entry.getLongKey())) {
				oldest = entry.getValue().sequence;
				pos = new ChunkPos(entry.getLongKey());
			}
		}
		return pos;
	}

	public void addTombstone(UUID uuid, long ofEpoch) {
		Tombstone known = tombstones.remove(uuid);
		tombstones.put(uuid, Tombstone.after(known, ofEpoch));
		anyTombstone = true;
		setDirty();
	}

	/**
	 * An entity was made with all that a copy of it held, items proof against Stands too: no stored copy stamped from the
	 * first number up to and without the second hands its own over any more. Does nothing for one without a tombstone.
	 */
	public void itemsAreBack(UUID uuid, long fromStamp, long untilStamp) {
		Tombstone known = tombstones.get(uuid);
		if (known != null && fromStamp < untilStamp) {
			long[] pairs = Arrays.copyOf(known.itemsBack(), known.itemsBack().length + 2);
			pairs[pairs.length - 2] = fromStamp;
			pairs[pairs.length - 1] = untilStamp;
			tombstones.put(uuid, new Tombstone(known.epoch(), known.copies(), pairs));
			setDirty();
		}
	}

	/** Whether the items proof against Stands in a stored copy with this stamp are with the entity already. */
	public boolean hasItemsBack(UUID uuid, long stamp) {
		Tombstone known = tombstones.get(uuid);
		return known != null && known.hasItemsBack(stamp);
	}

	/**
	 * A new copy of an entity was created while older ones may still wait in unloaded chunks: from now on the new one is
	 * the only one that may load. Does nothing for an entity without a tombstone.
	 */
	public void renewTombstone(UUID uuid, long ofEpoch) {
		Tombstone known = tombstones.get(uuid);
		if (known != null && known.epoch() != ofEpoch) {
			tombstones.put(uuid, new Tombstone(ofEpoch, known.copies(), known.itemsBack()));
			setDirty();
		}
	}

	/** The number a copy of the entity has to carry so that it may load; null while any may. */
	@Nullable
	public Long epochOf(UUID uuid) {
		Tombstone tombstone = tombstones.get(uuid);
		return tombstone != null ? tombstone.epoch() : null;
	}

	public boolean hasTombstone(UUID uuid) {
		return tombstones.containsKey(uuid);
	}

	public int tombstoneCount() {
		return tombstones.size();
	}

	/**
	 * Admits, one by one, the entities a rewind is about to recreate or take away while a copy of each waits in an
	 * unloaded chunk: one already recorded needs no room, any other takes one of the places still free.
	 *
	 * @param store the Overworld's store, or null when there is none yet
	 */
	public static Predicate<UUID> tombstoneAdmission(@Nullable PendingStore store) {
		int[] room = {Math.max(0, tombstoneCap - (store != null ? store.tombstones.size() : 0))};
		return uuid -> store != null && store.tombstones.containsKey(uuid) || room[0]-- > 0;
	}

	/** Sets the cap for a test; null restores {@link #MAX_TOMBSTONES}. */
	public static void tombstoneCapForTests(@Nullable Integer cap) {
		tombstoneCap = cap != null ? cap : MAX_TOMBSTONES;
	}

	/**
	 * Whether an entity loading from a chunk is a copy that must not come back. A copy it stops is counted off.
	 *
	 * @param stamp the rewind stamped on the loading copy, or -1
	 */
	public boolean stops(UUID uuid, long stamp) {
		Tombstone tombstone = tombstones.get(uuid);
		if (tombstone == null || tombstone.epoch() == stamp) {
			return false;
		}
		if (tombstone.copies() <= 1) {
			tombstones.remove(uuid);
		}
		else {
			tombstones.put(uuid, new Tombstone(tombstone.epoch(), tombstone.copies() - 1, tombstone.itemsBack()));
		}
		setDirty();
		return true;
	}

	public void putPlayer(UUID uuid, EntityImage image) {
		players.put(uuid, image);
		anyPlayer = true;
		setDirty();
	}

	@Nullable
	public EntityImage player(UUID uuid) {
		return players.get(uuid);
	}

	public Map<UUID, EntityImage> players() {
		return players;
	}

	public void removePlayer(UUID uuid) {
		if (players.remove(uuid) != null) {
			setDirty();
		}
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLong("nextSequence", nextSequence);
		tag.putLong("epoch", epoch);
		ListTag savedPatches = new ListTag();
		for (Long2ObjectMap.Entry<ChunkPatch> entry : patches.long2ObjectEntrySet()) {
			CompoundTag patch = entry.getValue().save();
			patch.putLong("chunk", entry.getLongKey());
			savedPatches.add(patch);
		}
		tag.put("patches", savedPatches);
		ListTag savedTombstones = new ListTag();
		for (Map.Entry<UUID, Tombstone> entry : tombstones.entrySet()) {
			CompoundTag tombstone = new CompoundTag();
			tombstone.putUUID("uuid", entry.getKey());
			tombstone.putLong("epoch", entry.getValue().epoch());
			tombstone.putInt("copies", entry.getValue().copies());
			if (entry.getValue().itemsBack().length > 0) {
				tombstone.putLongArray(ITEMS_BACK, entry.getValue().itemsBack());
			}
			savedTombstones.add(tombstone);
		}
		tag.put("tombstones", savedTombstones);
		ListTag savedPlayers = new ListTag();
		for (Map.Entry<UUID, EntityImage> entry : players.entrySet()) {
			CompoundTag player = new CompoundTag();
			player.putUUID("uuid", entry.getKey());
			player.putString("dimension", entry.getValue().dimension().location().toString());
			if (entry.getValue().vehicle() != null) {
				player.putUUID("vehicle", entry.getValue().vehicle());
			}
			player.put("data", entry.getValue().data().decode());
			savedPlayers.add(player);
		}
		tag.put("players", savedPlayers);
		return tag;
	}

	/** Reads a store as the world's storage does when a level comes up. */
	public static PendingStore load(CompoundTag tag, HolderLookup.Provider registries) {
		PendingStore store = new PendingStore();
		store.nextSequence = Math.max(1L, tag.getLong("nextSequence"));
		store.epoch = tag.getLong("epoch");
		HolderGetter<Block> blocks = registries.lookupOrThrow(Registries.BLOCK);
		ListTag savedPatches = tag.getList("patches", Tag.TAG_COMPOUND);
		for (int index = 0; index < savedPatches.size(); index++) {
			CompoundTag saved = savedPatches.getCompound(index);
			ChunkPatch patch = ChunkPatch.load(saved, blocks);
			store.patches.put(saved.getLong("chunk"), patch);
			store.patchBytes += patch.size();
		}
		ListTag savedTombstones = tag.getList("tombstones", Tag.TAG_COMPOUND);
		for (int index = 0; index < savedTombstones.size(); index++) {
			CompoundTag saved = savedTombstones.getCompound(index);
			if (saved.hasUUID("uuid")) {
				store.tombstones.put(saved.getUUID("uuid"),
						new Tombstone(saved.getLong("epoch"), Math.max(1, saved.getInt("copies")), saved.getLongArray(ITEMS_BACK)));
			}
		}
		ListTag savedPlayers = tag.getList("players", Tag.TAG_COMPOUND);
		for (int index = 0; index < savedPlayers.size(); index++) {
			CompoundTag saved = savedPlayers.getCompound(index);
			ResourceLocation dimension = ResourceLocation.tryParse(saved.getString("dimension"));
			if (saved.hasUUID("uuid") && dimension != null) {
				ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimension);
				// a player's data goes back wherever he stood: his image's chunk is not asked for
				store.players.put(saved.getUUID("uuid"), new EntityImage(TagBytes.of(saved.getCompound("data")), key,
						saved.hasUUID("vehicle") ? saved.getUUID("vehicle") : null, ChunkPos.ZERO.toLong()));
			}
		}
		return store;
	}
}
