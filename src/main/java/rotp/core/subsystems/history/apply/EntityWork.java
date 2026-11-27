package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.Collections;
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
	private static final Logger LOGGER = LogUtils.getLogger();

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

		private int discarded;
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
				plan.creations.add(new Creation(uuid, image, ledger.keptAttachments.get(uuid)));
				plan.returned++;
				plan.settled.add(uuid);
				if (!ledger.destroyed.contains(uuid)) {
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
				plan.tombstones.add(uuid);
				plan.settled.add(uuid);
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
		for (Removal removal : plan.removals) {
			Entity entity = removal.entity();
			if (entity instanceof LivingEntity living && StandLinks.callBack(living)) {
				plan.standsCalledBack.add(entity.getUUID());
			}
		}
		runtime.guardJoins(true);
		try {
			for (Removal removal : plan.removals) {
				runtime.ownWork(removal.entity());
				removal.entity().discard();
				plan.discarded++;
			}
		}
		finally {
			runtime.guardJoins(false);
		}
		Map<UUID, EntityImage> previous = new HashMap<>();
		for (Removal removal : plan.removals) {
			if (removal.before() != null) {
				previous.put(removal.entity().getUUID(), removal.before());
			}
		}
		Map<UUID, Entity> made = new HashMap<>();
		for (Creation creation : plan.creations) {
			EntityImage current = previous.get(creation.uuid());
			Entity fresh = add(runtime, creation.image(), epoch, current, creation.lastKeptAttachments());
			if (fresh != null) {
				plan.created.add(fresh);
				made.put(creation.uuid(), fresh);
			}
			else {
				if (current != null && !StandProofHistory.protectedStacks(current.data().decode(),
						runtime.server.registryAccess()).isEmpty()) {
					throw new IllegalStateException("Could not rewind a history entity carrying a protected item");
				}
				plan.failed++;
			}
		}
		for (Creation creation : plan.creations) {
			mount(runtime.server, made, made.get(creation.uuid()), creation.image());
		}
	}

	/** Takes the apply back as far as it got: the created entities go, the removed ones return as they were. */
	public static void undo(HistoryRuntime runtime, Plan plan) {
		runtime.guardJoins(true);
		try {
			for (int index = plan.created.size() - 1; index >= 0; index--) {
				runtime.ownWork(plan.created.get(index));
				plan.created.get(index).discard();
			}
		}
		finally {
			runtime.guardJoins(false);
		}
		plan.created.clear();
		Map<UUID, Entity> made = new HashMap<>();
		List<Removal> done = plan.removals.subList(0, plan.discarded);
		for (Removal removal : done) {
			if (removal.before() != null) {
				Entity back = add(runtime, removal.before(), -1L, null, null);
				if (back != null) {
					made.put(back.getUUID(), back);
				}
			}
		}
		for (Removal removal : done) {
			if (removal.before() != null) {
				mount(runtime.server, made, made.get(removal.entity().getUUID()), removal.before());
			}
		}
		plan.discarded = 0;
	}

	@Nullable
	private static Entity add(HistoryRuntime runtime, EntityImage image, long epoch, @Nullable EntityImage current,
			@Nullable TagBytes lastKeptAttachments) {
		Entity fresh = EntityImages.create(image, runtime.server, epoch, current, lastKeptAttachments);
		if (fresh == null) {
			return null;
		}
		runtime.ownWork(fresh);
		if (!((ServerLevel) fresh.level()).addFreshEntity(fresh)) {
			LOGGER.warn("World history: {} could not join its level again", fresh);
			return null;
		}
		return fresh;
	}

	private static void mount(MinecraftServer server, Map<UUID, Entity> made, @Nullable Entity rider, EntityImage image) {
		if (rider == null || image.vehicle() == null) {
			return;
		}
		Entity vehicle = made.get(image.vehicle());
		if (vehicle == null) {
			ServerLevel level = server.getLevel(image.dimension());
			vehicle = level != null ? level.getEntity(image.vehicle()) : null;
		}
		if (vehicle != null && vehicle != rider && !vehicle.isRemoved() && vehicle.level() == rider.level()) {
			rider.startRiding(vehicle, true);
		}
	}
}
