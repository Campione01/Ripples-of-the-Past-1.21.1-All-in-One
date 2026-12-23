package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.api.history.RewindRequest;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.session.EntityLedger;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.world.InMemoryEntities;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The entities of a whole-world rewind. An entity that differs from the mark is taken out and created again from the
 * mark's saved data, which is what every mod supports because a chunk load does the same. An entity created since
 * the mark is taken out; one that is gone is created.
 */
public final class EntityWork {
	private EntityWork() {}

	/** An entity to take out, with what it is now for the inverse (null: a type the game does not save). */
	public record Removal(Entity entity, @Nullable EntityImage before) {}

	public record Creation(UUID uuid, EntityImage image, @Nullable TagBytes lastKeptAttachments) {}

	private record Rider(Entity entity, UUID uuid, EntityImage image, EntityImage current) {}

	public static final class Plan {
		public final List<Removal> removals = new ArrayList<>();
		public final List<Creation> creations = new ArrayList<>();
		/** Copies left in unloaded chunks that must not come back. */
		public final List<UUID> tombstones = new ArrayList<>();
		/** Entries of the session's ledger this rewind settles. */
		public final Set<UUID> settled = new HashSet<>();
		public int removed;
		public int reloaded;
		public int returned;
		public int unchanged;
		public int left;
		public int failed;
		/**
		 * Whether somebody the game does not take, or a mod that has a say, keeps the rest from being tried. If not, the
		 * exchange fails all the same, but only once everybody was tried, and a rider who is not let on stays beside
		 * what they rode.
		 */
		public boolean stopsAtFirst = true;
		/** Who was not taken, and why. */
		public final Map<UUID, RuntimeException> notTaken = new LinkedHashMap<>();
		/** Riders who were not let on, and why. */
		public final Map<UUID, RuntimeException> notSeated = new LinkedHashMap<>();

		private int discarded;
		private final Map<UUID, UUID> transientMounts = new HashMap<>();
		public final List<Entity> created = new ArrayList<>();
		public final List<UUID> standsCalledBack = new ArrayList<>();
	}

	static Map<UUID, Entity> liveEntities(MinecraftServer server) {
		Map<UUID, Entity> live = new HashMap<>();
		for (ServerLevel level : server.getAllLevels()) {
			InMemoryEntities.forEach(level, entity -> {
				if (!entity.isRemoved() && EntityImages.concerns(entity)) {
					live.put(entity.getUUID(), entity);
				}
			});
		}
		return live;
	}

	public static Plan stage(WholeWorldSessionImpl session, RewindRequest request, Map<UUID, Entity> live,
			Map<ResourceKey<Level>, HeldByTimeStop> held, HolderLookup.Provider registries) {
		return stage(session, request, live, held, registries, uuid -> true);
	}

	/**
	 * @param admitTombstone whether the pending store has room to stop the stored copy of an entity the rewind would
	 *        recreate or take away; one it refuses is left as it is
	 */
	public static Plan stage(WholeWorldSessionImpl session, RewindRequest request, Map<UUID, Entity> live,
			Map<ResourceKey<Level>, HeldByTimeStop> held, HolderLookup.Provider registries,
			Predicate<UUID> admitTombstone) {
		EntityLedger ledger = session.ledger;
		boolean ranged = session.ranged();
		Plan plan = new Plan();
		List<Rider> riders = new ArrayList<>();
		for (Map.Entry<UUID, EntityImage> entry : ledger.marked.entrySet()) {
			UUID uuid = entry.getKey();
			EntityImage image = entry.getValue();
			Entity now = live.get(uuid);
			if (request.untouched().contains(uuid) || StandProofHistory.keepDrop(now)
					|| StandProofHistory.wasProtectedDrop(image.data().decode(), registries)) {
				plan.left++;
				continue;
			}
			if (ranged && !session.reaches(image.dimension(), image.chunk()) && !reachesNow(session, uuid, now, false)) {
				// neither where it stood at the mark nor where it is now has been near a player
				plan.left++;
				continue;
			}
			if (now == null && ledger.storedAsMarked.contains(uuid)) {
				// stored with an unloaded chunk as it was at the mark
				plan.unchanged++;
				continue;
			}
			if (now == null) {
				boolean stored = !ledger.destroyed.contains(uuid);
				if (stored && !admitTombstone.test(uuid)) {
					plan.left++;
					continue;
				}
				plan.creations.add(new Creation(uuid, image, ledger.keptAttachments.get(uuid)));
				plan.returned++;
				plan.settled.add(uuid);
				if (stored) {
					plan.tombstones.add(uuid);
				}
				continue;
			}
			CompoundTag saved = isHeld(held, now) ? null : EntityImages.save(now);
			if (saved == null) {
				plan.left++;
				continue;
			}
			EntityImage current = EntityImages.image(now, saved);
			CompoundTag comparable = AttachmentHistory.entitySnapshot(saved);
			EntityImage comparison = comparable == saved ? current : EntityImages.image(now, comparable);
			if (EntityImages.same(image, comparison, comparable)) {
				plan.unchanged++;
				if (now.isPassenger() || now.isVehicle()) {
					riders.add(new Rider(now, uuid, image, current));
				}
				continue;
			}
			plan.removals.add(new Removal(now, current));
			plan.creations.add(new Creation(uuid, image, null));
			plan.reloaded++;
			plan.settled.add(uuid);
		}
		for (UUID uuid : ledger.created) {
			if (request.untouched().contains(uuid)) {
				plan.left++;
				continue;
			}
			Entity now = live.get(uuid);
			if (ranged && !reachesNow(session, uuid, now, true)) {
				plan.left++;
			}
			else if (now == null) {
				if (admitTombstone.test(uuid)) {
					plan.tombstones.add(uuid);
					plan.settled.add(uuid);
				}
				else {
					plan.left++;
				}
			}
			else if (isHeld(held, now) || StandProofHistory.hasProtectedContents(now)) {
				plan.left++;
			}
			else {
				plan.removals.add(new Removal(now, EntityImages.image(now)));
				plan.removed++;
				plan.settled.add(uuid);
			}
		}
		keepRidersTogether(plan, riders);
		return plan;
	}

	/**
	 * Whether the session's range reaches the entity where it is: in memory, its chunk; out of memory, the chunk it
	 * left from or was destroyed in.
	 *
	 * @param ifUnknown the answer for an entity that is not in memory and left no place behind
	 */
	private static boolean reachesNow(WholeWorldSessionImpl session, UUID uuid, @Nullable Entity now, boolean ifUnknown) {
		if (now != null) {
			return session.reaches(now.level().dimension(), now.chunkPosition().toLong());
		}
		EntityLedger.Place place = session.ledger.lastPlace.get(uuid);
		return place != null ? session.reaches(place.dimension(), place.chunk()) : ifUnknown;
	}

	// taking a vehicle out drops its riders, so an unchanged rider or vehicle of a replaced one is replaced with it
	private static void keepRidersTogether(Plan plan, List<Rider> riders) {
		if (riders.isEmpty() || plan.removals.isEmpty()) {
			return;
		}
		Set<Entity> leaving = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Removal removal : plan.removals) {
			leaving.add(removal.entity());
		}
		boolean grew = true;
		while (grew) {
			grew = false;
			for (Rider rider : riders) {
				Entity entity = rider.entity();
				if (leaving.contains(entity) || !touches(entity, leaving)) {
					continue;
				}
				leaving.add(entity);
				plan.removals.add(new Removal(entity, rider.current()));
				plan.creations.add(new Creation(rider.uuid(), rider.image(), null));
				plan.unchanged--;
				plan.reloaded++;
				plan.settled.add(rider.uuid());
				grew = true;
			}
		}
	}

	private static boolean touches(Entity entity, Set<Entity> leaving) {
		Entity vehicle = entity.getVehicle();
		if (vehicle != null && leaving.contains(vehicle)) {
			return true;
		}
		for (Entity passenger : entity.getPassengers()) {
			if (leaving.contains(passenger)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isHeld(Map<ResourceKey<Level>, HeldByTimeStop> held, Entity entity) {
		HeldByTimeStop ofLevel = held.get(entity.level().dimension());
		return ofLevel != null && (ofLevel.holds(entity) || ofLevel.keptUpBy(entity));
	}

	/** @param epoch the rewind's number, stamped on every entity it creates */
	public static void apply(HistoryRuntime runtime, Plan plan, long epoch) {
		Map<UUID, EntityImage> previous = new HashMap<>();
		for (Removal removal : plan.removals) {
			Entity entity = removal.entity();
			if (entity.isRemoved() || removal.before() == null && entity.getEncodeId() != null) {
				throw new IllegalStateException("No live history inverse for " + removal.entity().getUUID());
			}
			if (removal.before() != null) {
				previous.put(entity.getUUID(), removal.before());
			}
			else if (entity.getVehicle() != null) {
				plan.transientMounts.put(entity.getUUID(), entity.getVehicle().getUUID());
			}
		}
		for (Removal removal : plan.removals) {
			Entity entity = removal.entity();
			if (entity instanceof LivingEntity living && StandLinks.isOut(living)) {
				plan.standsCalledBack.add(entity.getUUID());
				StandLinks.callBack(living);
			}
		}
		runtime.guardJoins(true);
		try {
			for (Removal removal : plan.removals) {
				plan.discarded++;
				discard(runtime, removal.entity());
			}
		}
		finally {
			runtime.guardJoins(false);
		}
		Map<UUID, Entity> made = new HashMap<>();
		for (Creation creation : plan.creations) {
			try {
				Entity fresh = add(runtime, creation.uuid(), creation.image(), epoch, previous.get(creation.uuid()),
						creation.lastKeptAttachments(), plan.created);
				made.put(creation.uuid(), fresh);
			}
			catch (RuntimeException failure) {
				plan.failed++;
				if (plan.stopsAtFirst) {
					throw failure;
				}
				plan.notTaken.put(creation.uuid(), failure);
			}
		}
		if (!plan.notTaken.isEmpty()) {
			throw new IllegalStateException("Not taken: " + plan.notTaken.keySet());
		}
		for (Creation creation : plan.creations) {
			try {
				mount(made, made.get(creation.uuid()), creation.image().vehicle());
			}
			catch (RuntimeException failure) {
				if (plan.stopsAtFirst) {
					throw failure;
				}
				plan.notSeated.put(creation.uuid(), failure);
			}
		}
	}

	/** Takes the apply back as far as it got: the created entities go, the removed ones return as they were. */
	public static void undo(HistoryRuntime runtime, Plan plan) {
		Recovery recovery = new Recovery();
		runtime.guardJoins(true);
		try {
			for (int index = plan.created.size() - 1; index >= 0; index--) {
				Entity created = plan.created.get(index);
				if (created.isAddedToLevel() && !created.isRemoved()) {
					recovery.attempt(() -> discard(runtime, created));
				}
			}
		}
		finally {
			runtime.guardJoins(false);
		}
		plan.created.clear();
		Map<UUID, Entity> made = new HashMap<>();
		List<Removal> done = plan.removals.subList(0, plan.discarded);
		for (Removal removal : done) {
			if (removal.entity().isRemoved()) {
				UUID uuid = removal.entity().getUUID();
				recovery.attempt(() -> made.put(uuid, removal.before() != null
						? add(runtime, uuid, removal.before(), -1L, null, null, null)
						: revive(runtime, removal.entity())));
			}
		}
		for (Removal removal : done) {
			Entity back = made.get(removal.entity().getUUID());
			if (back != null) {
				UUID vehicle = removal.before() != null ? removal.before().vehicle() : plan.transientMounts.get(back.getUUID());
				recovery.attempt(() -> mount(made, back, vehicle));
			}
		}
		plan.discarded = 0;
		recovery.throwIfFailed();
	}

	// A transient post-mark entity has no saved form. Its own instance is the prebuilt inverse.
	private static Entity revive(HistoryRuntime runtime, Entity entity) {
		entity.revive();
		runtime.ownWork(entity);
		if (!((ServerLevel) entity.level()).addFreshEntity(entity) || entity.isRemoved()) {
			throw new IllegalStateException("Could not return transient history entity " + entity.getUUID());
		}
		return entity;
	}

	private static void discard(HistoryRuntime runtime, Entity entity) {
		runtime.ownWork(entity);
		entity.discard();
		if (!entity.isRemoved()) {
			throw new IllegalStateException("Could not remove history entity " + entity.getUUID());
		}
	}

	private static Entity add(HistoryRuntime runtime, UUID uuid, EntityImage image, long epoch,
			@Nullable EntityImage current, @Nullable TagBytes lastKeptAttachments, @Nullable List<Entity> undo) {
		Entity fresh = EntityImages.create(image, runtime.server, epoch, current, lastKeptAttachments);
		if (fresh == null || !uuid.equals(fresh.getUUID())) {
			throw new IllegalStateException("Could not create history entity " + uuid);
		}
		if (undo != null) {
			undo.add(fresh);
		}
		runtime.ownWork(fresh);
		if (!((ServerLevel) fresh.level()).addFreshEntity(fresh) || fresh.isRemoved()) {
			throw new IllegalStateException("Could not add history entity " + uuid);
		}
		return fresh;
	}

	private static void mount(Map<UUID, Entity> made, Entity rider, @Nullable UUID vehicleId) {
		if (vehicleId == null) return;
		Entity vehicle = made.get(vehicleId);
		if (vehicle == null) vehicle = ((ServerLevel) rider.level()).getEntity(vehicleId);
		if (vehicle != null && vehicle != rider && !vehicle.isRemoved() && vehicle.level() == rider.level()) {
			if (rider.getVehicle() != vehicle && !rider.startRiding(vehicle, true)) {
				throw new IllegalStateException("Could not remount history entity " + rider.getUUID());
			}
		}
	}
}
