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
	/**
	 * By the id a note knows it by, the id of the body it has now or had last; none while that is the noted one. Two notes can
	 * know one creature by two ids, if it was turned in between.
	 */
	private final Map<UUID, UUID> bodies = new HashMap<>();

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
		if (known != null && (known.gone.retainAll(watched) | known.bodies.keySet().retainAll(watched)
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

	/** The ids by which notes know the one who has this body. */
	private static List<UUID> notedIds(@Nullable NotedBeings known, UUID body) {
		List<UUID> ids = new ArrayList<>();
		if (watched.contains(body) && (known == null || !known.bodies.containsKey(body))) {
			ids.add(body);
		}
		if (known != null) {
			known.bodies.forEach((noted, now) -> {
				if (now.equals(body)) {
					ids.add(noted);
				}
			});
		}
		return ids;
	}

	/** Every note that knows the one who had this body looks for them in the other from here on. */
	private void goesOn(UUID former, UUID body) {
		for (UUID noted : notedIds(this, former)) {
			if (noted.equals(body)) {
				bodies.remove(noted);
			}
			else {
				bodies.put(noted, body);
			}
			gone.remove(noted);
		}
		setDirty();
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
		// a thing that was turned into something is discarded like one that was picked up, but no note looks for it there
		List<UUID> noted = notedIds(existing(server), entity.getUUID());
		if (!noted.isEmpty()) {
			NotedBeings beings = of(server);
			beings.gone.addAll(noted);
			beings.setDirty();
		}
	}

	/** An entity is in a level: it came back, whoever brought it, and with it whatever it was turned into before. */
	public static void joined(MinecraftServer server, Entity entity) {
		NotedBeings known = existing(server);
		if (known == null) {
			return;
		}
		UUID uuid = entity.getUUID();
		UUID last = known.bodies.get(uuid);
		if (last != null) {
			known.goesOn(last, uuid);
		}
		else if (known.gone.removeAll(notedIds(known, uuid))) {
			known.setDirty();
		}
	}

	/** A creature or thing was turned into another one, which has an id of its own, or a rewind has taken that back. */
	public static void turned(MinecraftServer server, UUID from, UUID into) {
		if (!from.equals(into) && !notedIds(existing(server), from).isEmpty()) {
			of(server).goesOn(from, into);
		}
	}

	private static NotedBeings load(CompoundTag tag, HolderLookup.Provider registries) {
		NotedBeings beings = new NotedBeings();
		beings.gone.addAll(SavedBeings.loadIds(tag.getList("gone", Tag.TAG_INT_ARRAY)));
		ListTag turned = tag.getList("turned", Tag.TAG_COMPOUND);
		for (int index = 0; index < turned.size(); index++) {
			CompoundTag saved = turned.getCompound(index);
			beings.bodies.put(saved.getUUID("from"), saved.getUUID("into"));
		}
		return beings;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.put("gone", SavedBeings.saveIds(gone));
		ListTag saved = new ListTag();
		bodies.forEach((noted, body) -> {
			CompoundTag pair = new CompoundTag();
			pair.putUUID("into", body);
			pair.putUUID("from", noted);
			saved.add(pair);
		});
		tag.put("turned", saved);
		return tag;
	}
}
