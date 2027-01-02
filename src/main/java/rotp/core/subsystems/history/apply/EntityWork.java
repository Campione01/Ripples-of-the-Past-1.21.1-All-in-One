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
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.StandHands;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.area.AreaRuntime;
import rotp.core.subsystems.history.area.NotedBeings;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.session.EntityLedger;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.history.world.InMemoryEntities;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The entities of a whole-world rewind. An entity that differs from the mark is taken out and created again from the
 * mark's saved data, which is what every mod supports because a chunk load does the same. Where that data is not enough
 * for its type, the entity takes the mark's state back itself, see {@link EntityCopies}. An entity created since the mark
 * is taken out; one that is gone is created.
 */
public final class EntityWork {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final double MOUNT_REACH_BLOCKS = 2.0;

	private EntityWork() {}

	/** An entity to take out, with what it is now for the inverse (null: the object alone is the inverse). */
	public record Removal(Entity entity, @Nullable EntityImage before) {}

	public record Creation(UUID uuid, EntityImage image, @Nullable TagBytes lastKeptAttachments) {}

	/**
	 * An entity that comes back as the object it is.
	 *
	 * @param before what it is now, for the inverse; null if it was destroyed since the mark
	 */
	public record Return(UUID uuid, EntityImage image, Entity object, @Nullable EntityImage before,
			@Nullable TagBytes lastKeptAttachments) {}

	/** @param asItself whether it is a {@link Return} if it has to be replaced */
	private record Rider(Entity entity, UUID uuid, EntityImage image, EntityImage current, boolean asItself) {}

	private record Laid(ServerLevel level, Vec3 at, List<ItemStack> stacks) {}

	public static final class Plan {
		public final List<Removal> removals = new ArrayList<>();
		public final List<Creation> creations = new ArrayList<>();
		public final List<Return> returns = new ArrayList<>();
		/** Copies left in unloaded chunks that must not come back. */
		public final List<UUID> tombstones = new ArrayList<>();
		/** Entries of the session's ledger this rewind settles. */
		public final Set<UUID> settled = new HashSet<>();
		/**
		 * Whether an entity that cannot come back stays as it is while the rest goes on. If not, it ends the apply, and
		 * the caller takes everything back.
		 */
		public boolean goesOn;
		/**
		 * Whether a rider is taken to what they rode, wherever that is. If not, they only get on if it is where they are:
		 * under a square each goes back to where they came in, and some of what they rode stays.
		 */
		public boolean mountsAnywhere = true;
		public int removed;
		public int reloaded;
		public int returned;
		public int unchanged;
		public int left;
		/** Those who stay as they are, in memory or with their chunk. */
		public final Set<UUID> leftAlone = new HashSet<>();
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

		private final List<Removal> taken = new ArrayList<>();
		private final List<Return> broughtBack = new ArrayList<>();
		private final List<Laid> laid = new ArrayList<>();
		private final Map<UUID, UUID> transientMounts = new HashMap<>();
		public final List<Entity> created = new ArrayList<>();
		/** Everybody who carries this apply's number now. */
		public final Set<UUID> stamped = new HashSet<>();
		/** Users whose Stand was out until the rewind called it back, with what it held. */
		public final Map<UUID, StandHands> standsCalledBack = new LinkedHashMap<>();
		/** Of those the ones that stay as they were, with their Stands out. */
		public final List<UUID> standsStillOut = new ArrayList<>();

		private void leaveAlone(UUID uuid) {
			left++;
			leftAlone.add(uuid);
		}

		/** The entities this apply gave the mark's state, new ones and those that took it back themselves. */
		public List<Entity> restored() {
			List<Entity> restored = new ArrayList<>(created);
			broughtBack.forEach(back -> restored.add(back.object()));
			return restored;
		}

		/**
		 * Lays what no longer fitted, what those held that could not come back, and the items proof against Stands of those
		 * who went. Not to be taken back any more.
		 */
		public void layLeftovers() {
			for (Laid here : laid) {
				Leftovers.lay(here.level(), here.at(), here.stacks());
			}
			laid.clear();
		}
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

	/**
	 * @param kept           what those who stay have by now of what there is only one of
	 * @param admitTombstone whether the pending store has room to stop the stored copy of an entity the rewind would
	 *        recreate or take away; one it refuses is left as it is
	 */
	static Plan stage(WholeWorldSessionImpl session, RewindRequest request, Map<UUID, Entity> live,
			Map<ResourceKey<Level>, HeldByTimeStop> held, KeptStands kept, HolderLookup.Provider registries,
			Predicate<UUID> admitTombstone) {
		EntityLedger ledger = session.ledger;
		boolean ranged = session.ranged();
		Plan plan = new Plan();
		List<Rider> riders = new ArrayList<>();
		for (Map.Entry<UUID, EntityImage> entry : ledger.marked.entrySet()) {
			UUID uuid = entry.getKey();
			EntityImage marked = entry.getValue();
			Entity now = live.get(uuid);
			if (request.untouched().contains(uuid) || now != null && isHeld(held, now)
					|| StandProofHistory.isItself(now)
					|| StandProofHistory.wasItself(marked.data().decode(), registries)) {
				plan.leaveAlone(uuid);
				continue;
			}
			if (ranged && !session.reaches(marked.dimension(), marked.chunk())
					&& !reachesNow(session, uuid, now, false)) {
				// neither where it stood at the mark nor where it is now has been near a player
				plan.leaveAlone(uuid);
				continue;
			}
			if (now == null && ledger.storedAsMarked.contains(uuid)) {
				// stored with an unloaded chunk as it was at the mark
				plan.unchanged++;
				continue;
			}
			Supplier<CompoundTag> dataNow = () -> now != null ? EntityImages.save(now) : null;
			EntityImage comes = kept.without(marked, dataNow);
			if (comes == null) {
				plan.leaveAlone(uuid);
				continue;
			}
			EntityImage image = WholeWorldRewind.asAsked(request, uuid, comes, dataNow);
			EntityLedger.Living living = ledger.living.get(uuid);
			if (now == null) {
				boolean stored = !ledger.destroyed.contains(uuid);
				Entity object = living != null ? living.destroyedObject(image.dimension()) : null;
				if (object != null && !stored) {
					plan.returns.add(new Return(uuid, image, object, null, ledger.keptAttachments.get(uuid)));
					plan.returned++;
					plan.settled.add(uuid);
					continue;
				}
				if (isGoneForGood(ledger, uuid)) {
					// its maker ended it, or it went with its chunk as the game lets it go
					plan.left++;
					continue;
				}
				if (stored && !admitTombstone.test(uuid)) {
					plan.leaveAlone(uuid);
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
			CompoundTag saved = EntityImages.save(now);
			if (saved == null) {
				plan.leaveAlone(uuid);
				continue;
			}
			EntityImage current = EntityImages.image(now, saved);
			CompoundTag comparable = AttachmentHistory.entitySnapshot(saved);
			EntityImage comparison = comparable == saved ? current : EntityImages.image(now, comparable);
			boolean asItself = living != null && living.takesBackItself(now, image.dimension());
			if (EntityImages.same(image, comparison, comparable)) {
				plan.unchanged++;
				if (now.isPassenger() || now.isVehicle()) {
					riders.add(new Rider(now, uuid, image, current, asItself));
				}
				continue;
			}
			if (living != null && living.isNeverSaved() && !asItself) {
				// in another level by now: there is no way back for the object, and no other can stand in for it
				plan.leaveAlone(uuid);
				continue;
			}
			replace(plan, now, uuid, image, current, asItself);
			plan.reloaded++;
			plan.settled.add(uuid);
		}
		for (UUID uuid : ledger.created) {
			if (request.untouched().contains(uuid)) {
				plan.leaveAlone(uuid);
				continue;
			}
			Entity now = live.get(uuid);
			if (isLeftOutThere(session, uuid, now)) {
				plan.leaveAlone(uuid);
			}
			else if (now == null) {
				if (admitTombstone.test(uuid)) {
					plan.tombstones.add(uuid);
					plan.settled.add(uuid);
				}
				else {
					plan.leaveAlone(uuid);
				}
			}
			else if (isHeld(held, now) || StandProofHistory.isItself(now)) {
				plan.leaveAlone(uuid);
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

	private static void replace(Plan plan, Entity now, UUID uuid, EntityImage image, EntityImage current, boolean asItself) {
		if (asItself) {
			plan.returns.add(new Return(uuid, image, now, current, null));
		}
		else {
			plan.removals.add(new Removal(now, current));
			plan.creations.add(new Creation(uuid, image, null));
		}
	}

	/**
	 * Whether the range leaves somebody created since the mark where they are. {@link GiveBack} asks the same before there is
	 * a plan: who stays keeps what they have. A creature that has turned is never left out there. If it cannot come back as
	 * what it was, {@link WholeWorldRewind} has it among the untouched; if it does, it is in no other place.
	 *
	 * @param now null if they are not in memory
	 */
	static boolean isLeftOutThere(WholeWorldSessionImpl session, UUID created, @Nullable Entity now) {
		return session.ranged() && !session.ledger.turned.containsKey(created)
				&& !session.ledger.displaced.containsKey(created) && !reachesNow(session, created, now, !session.ofSquare());
	}

	/** Whether one of the mark that is not there any more cannot come back: its type is never saved, and nobody killed it. */
	static boolean isGoneForGood(EntityLedger ledger, UUID marked) {
		EntityLedger.Living living = ledger.living.get(marked);
		return living != null && living.isNeverSaved()
				&& living.destroyedObject(ledger.marked.get(marked).dimension()) == null;
	}

	/**
	 * Whether the session's range reaches the entity where it is: in memory, its chunk; out of memory, the chunk it
	 * left from or was destroyed in.
	 *
	 * @param ifUnknown the answer for an entity that is not in memory and left no place behind
	 */
	static boolean reachesNow(WholeWorldSessionImpl session, UUID uuid, @Nullable Entity now, boolean ifUnknown) {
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
				replace(plan, entity, rider.uuid(), rider.image(), rider.current(), rider.asItself());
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

	static boolean isHeld(Map<ResourceKey<Level>, HeldByTimeStop> held, Entity entity) {
		HeldByTimeStop ofLevel = held.get(entity.level().dimension());
		return ofLevel != null && (ofLevel.holds(entity) || ofLevel.keptUpBy(entity));
	}

	/** @param epoch the rewind's number, stamped on every entity it creates or gives its state back */
	public static void apply(HistoryRuntime runtime, Plan plan, long epoch) {
		Map<UUID, Removal> replaced = new HashMap<>();
		for (Removal removal : plan.removals) {
			Entity entity = removal.entity();
			if (entity.isRemoved()) {
				throw new IllegalStateException("No live history inverse for " + entity.getUUID());
			}
			if (removal.before() != null) {
				replaced.put(entity.getUUID(), removal);
			}
			else if (entity.getVehicle() != null) {
				plan.transientMounts.put(entity.getUUID(), entity.getVehicle().getUUID());
			}
		}
		runtime.guardJoins(true);
		try {
			plan.removals.forEach(removal -> callStandBack(plan, removal.entity()));
			plan.returns.forEach(back -> callStandBack(plan, back.object()));
			for (Removal removal : plan.removals) {
				plan.taken.add(removal);
				discard(runtime, removal.entity());
			}
		}
		finally {
			runtime.guardJoins(false);
		}
		// in the order of the plan: whoever gets on first steers
		Map<UUID, Entity> made = new LinkedHashMap<>();
		Map<UUID, UUID> vehicles = new HashMap<>();
		for (Return back : plan.returns) {
			vehicles.put(back.uuid(), back.image().vehicle());
			step(plan, back.uuid(), plan.notTaken, () -> made.put(back.uuid(), bringBack(runtime, plan, back, epoch)), failure -> {
				if (back.before() != null) {
					vehicles.put(back.uuid(), back.before().vehicle());
					plan.reloaded--;
				}
				undoReturn(runtime, back);
				plan.broughtBack.remove(back);
				leave(plan, back.uuid(), back.image(), back.before() != null, runtime, failure);
			});
		}
		for (Creation creation : plan.creations) {
			UUID uuid = creation.uuid();
			Removal previous = replaced.get(uuid);
			vehicles.put(uuid, creation.image().vehicle());
			step(plan, uuid, plan.notTaken,
					() -> made.put(uuid, add(runtime, plan, creation, epoch, previous)),
					failure -> {
						if (previous != null) {
							made.put(uuid, putBack(runtime, previous));
							vehicles.put(uuid, previous.before().vehicle());
							plan.taken.remove(previous);
							plan.reloaded--;
						}
						leave(plan, uuid, creation.image(), previous != null, runtime, failure);
					});
		}
		if (!plan.notTaken.isEmpty()) {
			throw new IllegalStateException("Not taken: " + plan.notTaken.keySet());
		}
		for (Removal removal : plan.removals) {
			Entity gone = removal.entity();
			if (vehicles.containsKey(gone.getUUID())) {
				// a replaced one has them again, or they are over
				continue;
			}
			if (removal.before() != null) {
				CompoundTag before = removal.before().data().decode();
				layItems(plan, (ServerLevel) gone.level(), before,
						StandProofHistory.looseStacks(before, runtime.server.registryAccess()));
			}
			List<ItemStack> heldByStand = plan.standsCalledBack.getOrDefault(gone.getUUID(), StandHands.EMPTY).stacks()
					.stream().flatMap(stack -> StandProofHistory.looseStacks(stack).stream()).toList();
			if (!heldByStand.isEmpty()) {
				plan.laid.add(new Laid((ServerLevel) gone.level(), gone.position(), heldByStand));
			}
		}
		made.forEach((uuid, entity) -> step(plan, uuid, plan.notSeated,
				() -> mount(made, entity, vehicles.get(uuid), plan.mountsAnywhere),
				failure -> LogOnce.warn(LOGGER, entity.getType(), "World history: {} does not get on what it rode at the mark",
						EntityType.getKey(entity.getType()), failure)));
	}

	/** Calls the Stand of somebody back who goes or is put back; see {@link Plan#standsCalledBack}. */
	public static void callStandBack(Plan plan, Entity entity) {
		StandHands held = entity instanceof LivingEntity living ? StandLinks.recall(living) : null;
		if (held != null) {
			plan.standsCalledBack.put(entity.getUUID(), held);
		}
	}

	/**
	 * @param refused  gets the entity if the apply fails, but only once everybody was tried
	 * @param leaveOut settles the entity if the apply goes on without it
	 */
	private static void step(Plan plan, UUID uuid, Map<UUID, RuntimeException> refused, Runnable step,
			Consumer<Throwable> leaveOut) {
		if (plan.goesOn) {
			ForeignCode.run(step, leaveOut);
			return;
		}
		try {
			step.run();
		}
		catch (RuntimeException failure) {
			plan.failed++;
			if (plan.stopsAtFirst) {
				throw failure;
			}
			refused.put(uuid, failure);
		}
	}

	/** @param there whether it stands in its level as it was before the rewind */
	private static void leave(Plan plan, UUID uuid, EntityImage image, boolean there, HistoryRuntime runtime,
			Throwable failure) {
		plan.failed++;
		plan.left++;
		plan.settled.remove(uuid);
		CompoundTag copy = image.data().decode();
		// a copy in an unloaded chunk may come back with it
		boolean stored = plan.tombstones.remove(uuid);
		if (there && plan.standsCalledBack.containsKey(uuid)) {
			plan.standsStillOut.add(uuid);
		}
		if (there || stored) {
			plan.leftAlone.add(uuid);
		}
		if (!there) {
			plan.returned--;
			ServerLevel level = runtime.server.getLevel(image.dimension());
			if (!stored && level != null) {
				layItems(plan, level, copy, EntityCopies.items(copy, level.registryAccess()));
			}
		}
		LogOnce.warn(LOGGER, copy.getString("id"), "World history: {} cannot be put back and is left {}. The rest goes on",
				copy.getString("id"), there ? "as it is" : stored ? "with its chunk" : "out; what it held lies at its place", failure);
	}

	private static void layItems(Plan plan, ServerLevel level, CompoundTag at, List<ItemStack> stacks) {
		if (!stacks.isEmpty()) {
			plan.laid.add(new Laid(level, EntityCopies.positionOf(at), stacks));
		}
	}

	/** Takes the apply back as far as it got: the created entities go, the others are what and where they were. */
	public static void undo(HistoryRuntime runtime, Plan plan) {
		Recovery recovery = new Recovery();
		plan.laid.clear();
		plan.stamped.clear();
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
		Map<UUID, Entity> made = new LinkedHashMap<>();
		Map<UUID, UUID> vehicles = new HashMap<>();
		for (int index = plan.broughtBack.size() - 1; index >= 0; index--) {
			Return back = plan.broughtBack.get(index);
			recovery.attempt(() -> undoReturn(runtime, back));
			if (back.before() != null) {
				made.put(back.uuid(), back.object());
				vehicles.put(back.uuid(), back.before().vehicle());
			}
		}
		plan.broughtBack.clear();
		for (Removal removal : plan.taken) {
			if (removal.entity().isRemoved()) {
				UUID uuid = removal.entity().getUUID();
				recovery.attempt(() -> made.put(uuid, putBack(runtime, removal)));
				vehicles.put(uuid, removal.before() != null ? removal.before().vehicle() : plan.transientMounts.get(uuid));
			}
		}
		plan.taken.clear();
		made.forEach((uuid, entity) -> recovery.attempt(() -> mount(made, entity, vehicles.get(uuid), true)));
		recovery.throwIfFailed();
	}

	// ---- an entity that comes back as itself

	private static Entity bringBack(HistoryRuntime runtime, Plan plan, Return back, long epoch) {
		Entity object = back.object();
		ServerLevel level = (ServerLevel) object.level();
		CompoundTag present = back.before() != null ? back.before().data().decode() : null;
		if (present == null && !OutsideContents.letGoOfProofItems(object)) {
			throw new IllegalStateException("It holds what is proof against Stands and is somewhere else by now");
		}
		List<ItemStack> over = new ArrayList<>();
		CompoundTag copy = EntityImages.dataToReturn(back.image(), present, back.lastKeptAttachments(), level.registryAccess(),
				over);
		plan.broughtBack.add(back);
		over.addAll(giveState(runtime, object, copy, back.image(), epoch, false));
		layItems(plan, level, copy, over);
		plan.stamped.add(back.uuid());
		return object;
	}

	private static void undoReturn(HistoryRuntime runtime, Return back) {
		Entity object = back.object();
		if (back.before() != null) {
			CompoundTag before = back.before().data().decode();
			List<ItemStack> over = giveState(runtime, object, before, back.before(), -1L, true);
			Leftovers.lay((ServerLevel) object.level(), EntityCopies.positionOf(before), over);
		}
		else if (!object.isRemoved()) {
			runtime.guardJoins(true);
			try {
				discard(runtime, object);
			}
			finally {
				runtime.guardJoins(false);
			}
		}
	}

	/**
	 * Gives an object a state and puts it into its level if it is not there.
	 *
	 * @param epoch the rewind's number for it; below zero to take a rewind back: then all is as the state says
	 * @param surely see {@link #join}
	 * @return the items that did not fit into it
	 */
	private static List<ItemStack> giveState(HistoryRuntime runtime, Entity object, CompoundTag copy, EntityImage image,
			long epoch, boolean surely) {
		ServerLevel level = (ServerLevel) object.level();
		if (object.getVehicle() != null && !object.getVehicle().getUUID().equals(image.vehicle())) {
			object.stopRiding();
		}
		Vec3 at = EntityCopies.positionOf(copy);
		boolean there = !object.isRemoved();
		if (there && level.getChunkSource().getChunkNow(SectionPos.posToSectionCoord(at.x),
				SectionPos.posToSectionCoord(at.z)) == null) {
			// moving it would load the chunk in the middle of the rewind, so it goes and comes as with its chunk
			object.stopRiding();
			runtime.ownWork(object);
			object.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			there = false;
		}
		if (object.isRemoved()) {
			object.revive();
			runtime.madeBeings.replaced(object, object);
		}
		if (epoch >= 0L && object instanceof Mob mob) {
			// one made anew would know no way, and no enemy but the one its data names; to forget one notes the time of it
			mob.setTarget(null);
			mob.setLastHurtByMob(null);
			mob.getNavigation().stop();
		}
		List<ItemStack> over = EntityCopies.restore(object, copy, epoch >= 0L).over();
		EntityImages.stamp(object, epoch >= 0L ? epoch : EntityImages.stampOf(copy));
		if (!there) {
			join(runtime, object, surely);
		}
		else if (object instanceof Mob mob) {
			// one that joins its level hears this there
			TimeStopState.restoreLoadedMobIfNoStopHoldsIt(mob, level);
		}
		return over;
	}

	// ---- out and in

	private static void discard(HistoryRuntime runtime, Entity entity) {
		runtime.ownWork(entity);
		takeOut(entity);
	}

	/** Takes an entity out of its level, whatever its type does against that. */
	static void takeOut(Entity entity) {
		ForeignCode.run(entity::discard, failure -> LogOnce.warn(LOGGER, entity.getType(),
				"World history: {} failed while it was taken out", EntityType.getKey(entity.getType()), failure));
		if (!entity.isRemoved()) {
			// a type may outlive what others do to it, but this undoes its coming or puts another in its place
			entity.setRemoved(Entity.RemovalReason.DISCARDED);
		}
	}

	private static Entity add(HistoryRuntime runtime, Plan plan, Creation creation, long epoch,
			@Nullable Removal previous) {
		EntityImage image = creation.image();
		List<ItemStack> over = new ArrayList<>();
		Entity fresh = EntityImages.create(image, runtime.server, epoch, previous != null ? previous.before() : null,
				creation.lastKeptAttachments(), over);
		if (fresh == null || !creation.uuid().equals(fresh.getUUID())) {
			throw new IllegalStateException("Could not create history entity " + creation.uuid());
		}
		plan.created.add(fresh);
		try {
			join(runtime, fresh, false);
		}
		catch (RuntimeException failure) {
			plan.created.remove(plan.created.size() - 1);
			if (!fresh.isRemoved()) {
				// discarded, a chest boat would spill what lies down as its cargo besides
				EntityCopies.dispose(fresh);
			}
			throw failure;
		}
		if (previous != null) {
			runtime.madeBeings.replaced(previous.entity(), fresh);
		}
		layItems(plan, (ServerLevel) fresh.level(), image.data().decode(), over);
		plan.stamped.add(creation.uuid());
		return fresh;
	}

	/** Puts back what was taken out: a new object from its data, or the object itself where that keeps more. */
	private static Entity putBack(HistoryRuntime runtime, Removal removal) {
		Entity object = removal.entity();
		CompoundTag before = removal.before() != null ? removal.before().data().decode() : null;
		if (before != null && !EntityCopies.inParts(before)) {
			Entity fresh = EntityImages.create(removal.before(), runtime.server, -1L, null, null);
			if (fresh != null && fresh.getUUID().equals(object.getUUID())) {
				join(runtime, fresh, true);
				runtime.madeBeings.replaced(object, fresh);
				return fresh;
			}
		}
		object.revive();
		runtime.madeBeings.replaced(object, object);
		if (before != null) {
			Leftovers.lay((ServerLevel) object.level(), EntityCopies.positionOf(before),
					EntityCopies.restore(object, before, false).over());
		}
		join(runtime, object, true);
		return object;
	}

	/** @param surely see {@link #enter} */
	private static void join(HistoryRuntime runtime, Entity entity, boolean surely) {
		runtime.ownWork(entity);
		if (!enter(runtime, entity, surely)) {
			throw new IllegalStateException("Could not add history entity " + entity.getUUID());
		}
	}

	/**
	 * Puts an entity into its level.
	 *
	 * @param runtime null while the server stops
	 * @param surely  for an entity that was there a moment ago: whoever turns newcomers away has no say in it
	 * @return whether it is there now
	 */
	static boolean enter(@Nullable HistoryRuntime runtime, Entity entity, boolean surely) {
		ServerLevel level = (ServerLevel) entity.level();
		if (entity instanceof Mob creature) {
			CreatureStands.comesBack(creature);
		}
		if (level.addFreshEntity(entity) && !entity.isRemoved()) {
			return true;
		}
		return surely && !entity.isRemoved() && enterUnasked(runtime, entity);
	}

	/**
	 * Puts an entity into its level without the event with which a mod could turn it away.
	 *
	 * @param runtime null while the server stops
	 * @return whether it is there now
	 */
	public static boolean enterUnasked(@Nullable HistoryRuntime runtime, Entity entity) {
		ServerLevel level = (ServerLevel) entity.level();
		if (!((ServerLevelHistoryAccessor) level).jojo_ripples$entityManager().addNewEntityWithoutEvent(entity)) {
			return false;
		}
		entity.onAddedToLevel();
		if (runtime != null) {
			runtime.entityJoined(entity, false);
			if (AreaRuntime.remembering()) {
				runtime.areas.entityJoined(entity, false);
			}
		}
		if (NotedBeings.any()) {
			NotedBeings.joined(level.getServer(), entity);
		}
		return true;
	}

	/** Whether somebody stands where they could have got on. */
	static boolean isBeside(Entity rider, Entity vehicle) {
		return rider.getBoundingBox().inflate(MOUNT_REACH_BLOCKS).intersects(vehicle.getBoundingBox());
	}

	/** @param anywhere see {@link Plan#mountsAnywhere} */
	private static void mount(Map<UUID, Entity> made, Entity rider, @Nullable UUID vehicleId, boolean anywhere) {
		if (vehicleId == null) return;
		Entity vehicle = made.get(vehicleId);
		if (vehicle == null) vehicle = ((ServerLevel) rider.level()).getEntity(vehicleId);
		if (vehicle != null && vehicle != rider && !vehicle.isRemoved() && vehicle.level() == rider.level()
				&& (anywhere || isBeside(rider, vehicle))) {
			if (rider.getVehicle() != vehicle && !rider.startRiding(vehicle, true)) {
				throw new IllegalStateException("Could not remount history entity " + rider.getUUID());
			}
		}
	}
}
