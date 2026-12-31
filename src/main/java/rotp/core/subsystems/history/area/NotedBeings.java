package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Which creatures and things of the noted places are known to be gone for good. One that is merely out of sight, in a
 * chunk that is not loaded or in another dimension, is not: to bring it back would double it. One that was turned into
 * another creature is gone when that one is. Saved with the Overworld and left out of rewinds.
 */
public final class NotedBeings extends SavedData {
	public static final String NAME = "rotp_history_noted_beings";
	private static final SavedData.Factory<NotedBeings> FACTORY = new SavedData.Factory<>(NotedBeings::new, NotedBeings::load);

	/** The creatures and things of all notes. Empty while nobody has noted a place: then no event is looked at. */
	private static volatile Set<UUID> watched = Set.of();

	private final Set<UUID> gone = new HashSet<>();
	/** By the id of what it was turned into, the id a note knows it by. */
	private final Map<UUID, UUID> turned = new HashMap<>();

	/** Whether any creature or thing is watched; read by the event handlers before anything else. */
	public static boolean any() {
		return !watched.isEmpty();
	}

	static void stopWatching() {
		watched = Set.of();
	}

	static void watch(MinecraftServer server, Set<UUID> beings) {
		watched = Set.copyOf(beings);
		NotedBeings known = existing(server);
		// after a crash the world can hold somebody again whose death was saved already
		if (known != null && (known.gone.retainAll(watched) | known.turned.values().retainAll(watched)
				| known.gone.removeIf(uuid -> find(server, uuid) != null))) {
			known.setDirty();
		}
	}

	/** The creature or thing with this id if it is loaded in any dimension, alive or dying; else null. */
	@Nullable
	static Entity find(MinecraftServer server, UUID uuid) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(uuid);
			if (entity != null) {
				return entity;
			}
		}
		return null;
	}

	static boolean isGone(MinecraftServer server, UUID uuid) {
		NotedBeings known = existing(server);
		return known != null && known.gone.contains(uuid);
	}

	@Nullable
	private static NotedBeings existing(MinecraftServer server) {
		return server.overworld().getDataStorage().get(FACTORY, NAME);
	}

	private static NotedBeings of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
	}

	/** The id a note knows this one by, or null if no note does. */
	@Nullable
	private static UUID notedId(MinecraftServer server, UUID uuid) {
		return notedIds(server, uuid).stream().findFirst().orElse(null);
	}

	/** Its own first; another one besides, if one note has it as it is and another as the one a rewind has taken back since. */
	private static List<UUID> notedIds(MinecraftServer server, UUID uuid) {
		List<UUID> ids = new ArrayList<>();
		if (watched.contains(uuid)) {
			ids.add(uuid);
		}
		NotedBeings known = existing(server);
		if (known != null && known.turned.containsKey(uuid)) {
			ids.add(known.turned.get(uuid));
		}
		return ids;
	}

	/**
	 * An entity left its level.
	 *
	 * @param takenOut whether a rewind or an area write took it out
	 */
	public static void left(MinecraftServer server, Entity entity, boolean takenOut) {
		Entity.RemovalReason reason = entity.getRemovalReason();
		// a creature that is merely discarded was caught, put in a bucket or turned into another; a thing was picked up
		if (reason != Entity.RemovalReason.KILLED && (reason != Entity.RemovalReason.DISCARDED
				|| entity instanceof LivingEntity && !takenOut)) {
			return;
		}
		for (UUID noted : notedIds(server, entity.getUUID())) {
			if (!goesOnAsAnother(server, noted, entity.getUUID())) {
				NotedBeings beings = of(server);
				beings.gone.add(noted);
				beings.turned.remove(entity.getUUID());
				beings.setDirty();
			}
		}
	}

	// a thing that was turned into something is discarded like one that was picked up
	private static boolean goesOnAsAnother(MinecraftServer server, UUID noted, UUID body) {
		NotedBeings known = existing(server);
		return known != null && known.turned.entrySet().stream()
				.anyMatch(entry -> entry.getValue().equals(noted) && !entry.getKey().equals(body));
	}

	/** An entity is in a level: it came back, whoever brought it. */
	public static void joined(MinecraftServer server, Entity entity) {
		NotedBeings known = existing(server);
		if (known != null && known.gone.remove(entity.getUUID())) {
			known.setDirty();
		}
	}

	/** A creature or thing was turned into another one, which has an id of its own, or a rewind has taken that back. */
	public static void turned(MinecraftServer server, UUID from, UUID into) {
		UUID noted = from.equals(into) ? null : notedId(server, from);
		if (noted != null) {
			NotedBeings beings = of(server);
			beings.turned.remove(from);
			beings.turned.put(into, noted);
			beings.gone.remove(noted);
			beings.setDirty();
		}
	}

	private static NotedBeings load(CompoundTag tag, HolderLookup.Provider registries) {
		NotedBeings beings = new NotedBeings();
		beings.gone.addAll(SavedBeings.loadIds(tag.getList("gone", Tag.TAG_INT_ARRAY)));
		ListTag turned = tag.getList("turned", Tag.TAG_COMPOUND);
		for (int index = 0; index < turned.size(); index++) {
			CompoundTag saved = turned.getCompound(index);
			beings.turned.put(saved.getUUID("into"), saved.getUUID("from"));
		}
		return beings;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.put("gone", SavedBeings.saveIds(gone));
		ListTag saved = new ListTag();
		turned.forEach((into, from) -> {
			CompoundTag pair = new CompoundTag();
			pair.putUUID("into", into);
			pair.putUUID("from", from);
			saved.add(pair);
		});
		tag.put("turned", saved);
		return tag;
	}
}
