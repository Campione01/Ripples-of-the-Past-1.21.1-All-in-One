package rotp.core.subsystems.history.pending;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongPredicate;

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
	private static final int MAX_TOMBSTONES = 65_536;
	private static final SavedData.Factory<PendingStore> FACTORY = new SavedData.Factory<>(PendingStore::new, PendingStore::load);

	/** Whether any level of the running server holds one. Read by the event handlers before they look a store up. */
	public static volatile boolean anyPatch;
	public static volatile boolean anyTombstone;
	public static volatile boolean anyPlayer;

	/** A copy of an entity that must not load: every copy but the one stamped with this rewind. */
	public record Tombstone(long epoch, int copies) {}

	private final Long2ObjectOpenHashMap<ChunkPatch> patches = new Long2ObjectOpenHashMap<>();
	private final Map<UUID, Tombstone> tombstones = new LinkedHashMap<>();
	private final Map<UUID, EntityImage> players = new LinkedHashMap<>();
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
		tombstones.put(uuid, new Tombstone(ofEpoch, known != null ? known.copies() + 1 : 1));
		if (tombstones.size() > MAX_TOMBSTONES) {
			Iterator<UUID> oldest = tombstones.keySet().iterator();
			oldest.next();
			oldest.remove();
		}
		anyTombstone = true;
		setDirty();
	}

	public boolean hasTombstone(UUID uuid) {
		return tombstones.containsKey(uuid);
	}

	public int tombstoneCount() {
		return tombstones.size();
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
			tombstones.put(uuid, new Tombstone(tombstone.epoch(), tombstone.copies() - 1));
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
						new Tombstone(saved.getLong("epoch"), Math.max(1, saved.getInt("copies"))));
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
