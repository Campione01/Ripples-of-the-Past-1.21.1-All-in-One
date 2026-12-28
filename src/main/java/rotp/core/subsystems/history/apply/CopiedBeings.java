package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.WorldCopies.MadeEntity;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.world.InMemoryEntities;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Single beings put back for an ability with a history of its own. Server thread. */
public final class CopiedBeings {
	private static final Logger LOGGER = LogUtils.getLogger();

	private CopiedBeings() {}

	/** Gives a being the state of a copy; it stays the object it is. @return what did not fit into it */
	public static List<ItemStack> load(Entity being, EntityCopy copy, boolean proofItemsStay) {
		List<ItemStack> over = new ArrayList<>();
		CompoundTag data = dataToReturn(copy, EntityCopies.take(being, true), proofItemsStay, being.registryAccess(), over);
		over.addAll(EntityCopies.restore(being, data, proofItemsStay).over());
		TimeStopState.repinOrReleaseOnServer(being);
		return over;
	}

	/** The same, but a new object takes its place where that says more of the copy. */
	public static MadeEntity putBack(Entity being, EntityCopy copy, boolean proofItemsStay) {
		CompoundTag before = EntityCopies.take(being, true);
		List<ItemStack> over = new ArrayList<>();
		CompoundTag data = dataToReturn(copy, before, proofItemsStay, being.registryAccess(), over);
		EntityCopies.Restored restored = EntityCopies.restore(being, data, proofItemsStay);
		if (!restored.amiss().isEmpty() && !(being instanceof LivingEntity user && StandLinks.isOut(user))) {
			EntityCopies.Made made = EntityCopies.make(data, (ServerLevel) being.level(), proofItemsStay);
			if (made != null) {
				Entity fresh = made.being();
				if (fresh.getUUID().equals(being.getUUID())
						&& EntityCopies.amiss(fresh, data).size() < restored.amiss().size() && replace(being, fresh)) {
					over.addAll(made.over());
					if (proofItemsStay && before != null) {
						over.addAll(EntityCopies.handOn(fresh, StandProofHistory.withoutPlace(before, fresh.registryAccess())));
					}
					return new MadeEntity(fresh, over);
				}
				if (!fresh.isRemoved()) {
					EntityCopies.dispose(fresh);
				}
			}
		}
		TimeStopState.repinOrReleaseOnServer(being);
		over.addAll(restored.over());
		return new MadeEntity(being, over);
	}

	/** Puts an object into the place of another that has the same UUID. @return false if that one is there as before */
	private static boolean replace(Entity being, Entity fresh) {
		HistoryRuntime runtime = HistoryRuntime.of(being.getServer());
		Entity vehicle = being.getVehicle();
		List<Entity> riders = List.copyOf(being.getPassengers());
		EntityImages.stamp(fresh, EntityImages.stampOf(being));
		remove(being);
		boolean[] there = new boolean[1];
		ForeignCode.run(() -> there[0] = join(runtime, fresh), failure -> LogOnce.warn(LOGGER, fresh.getType(),
				"World history: another mod fails as a new {} joins; the one that was there stays", EntityType.getKey(fresh.getType()),
				failure));
		Entity now = fresh;
		if (!there[0]) {
			now = being;
			being.revive();
			if (!join(runtime, being)) {
				throw new IllegalStateException("Could not put back " + being);
			}
		}
		MadeBeings beings = madeBeings(being.getServer());
		if (beings != null) {
			beings.replaced(being, now);
		}
		if (vehicle != null && !vehicle.isRemoved()) {
			now.startRiding(vehicle, true);
		}
		for (Entity rider : riders) {
			if (!rider.isRemoved()) {
				rider.startRiding(now, true);
			}
		}
		return there[0];
	}

	/**
	 * A being for a copy of one that is gone, not yet in the level; null if none can be made, and as long as that one is in
	 * memory anywhere.
	 */
	@Nullable
	public static MadeEntity make(ServerLevel level, EntityCopy copy, boolean proofItemsStay) {
		MinecraftServer server = level.getServer();
		UUID uuid = EntityImages.uuidOf(copy.data());
		if (uuid != null && InMemoryEntities.find(server, uuid) != null) {
			return null;
		}
		MadeBeings beings = madeBeings(server);
		PendingStore store = PendingStore.existingGlobal(server);
		// a level may have stored it with a chunk
		boolean mayBeStored = uuid != null && beings != null && !beings.hasEnded(copy);
		if (mayBeStored && !PendingStore.tombstoneAdmission(store).test(uuid)) {
			LogOnce.warn(LOGGER, PendingStore.class, "World history: {} is not made again, because it may wait in an unloaded "
					+ "chunk and there is no room to remember that this one may not load", copy.data().getString("id"));
			return null;
		}
		List<ItemStack> over = new ArrayList<>();
		CompoundTag data = dataToReturn(copy, null, proofItemsStay, level.registryAccess(), over);
		Entity object = goneFrom(level, copy);
		Entity being;
		if (object != null && (!proofItemsStay || OutsideContents.letGoOfProofItems(object))) {
			object.revive();
			being = object;
			over.addAll(EntityCopies.restore(object, data, proofItemsStay).over());
		}
		else {
			EntityCopies.Made made = EntityCopies.make(data, level, proofItemsStay);
			if (made == null) {
				return null;
			}
			being = made.being();
			over.addAll(made.over());
		}
		Long epoch = store != null ? store.epochOf(being.getUUID()) : null;
		if (mayBeStored) {
			epoch = PendingStore.global(server).nextEpoch();
		}
		if (epoch != null) {
			// older copies of it wait in unloaded chunks, and without the number it would be taken for one of them
			EntityImages.stamp(being, epoch);
		}
		if (beings != null) {
			beings.made(being, copy.source(), mayBeStored, proofItemsStay ? null : EntityImages.stampOf(copy.data()));
		}
		return new MadeEntity(being, over);
	}

	/**
	 * Whether {@link #make} gives a being once the one the copy was taken of is gone. Nothing is left of the trial. Nobody can
	 * say of an object with an item proof against Stands in it whether it will let go of that, so then it does not count.
	 */
	public static boolean canMake(ServerLevel level, EntityCopy copy) {
		Entity object = goneFrom(level, copy);
		CompoundTag held = object != null ? EntityCopies.take(object, true) : null;
		return object != null && (held == null || !StandProofHistory.hasProtectedContents(held, level.registryAccess()))
				|| EntityCopies.canMake(copy.data(), level);
	}

	private static boolean join(@Nullable HistoryRuntime runtime, Entity being) {
		BooleanSupplier joins = () -> EntityWork.enter(runtime, being, true);
		return runtime != null ? runtime.areas.putBack(joins) : joins.getAsBoolean();
	}

	/** Brings a being into its level, also where another mod turns newcomers away. */
	public static boolean enter(Entity being) {
		boolean there = join(HistoryRuntime.of(being.getServer()), being);
		MadeBeings beings = madeBeings(being.getServer());
		if (there && beings != null) {
			beings.entered(being);
		}
		return there;
	}

	/** Those of the server, also while it stops: what is stored then loads the next time it runs. */
	@Nullable
	private static MadeBeings madeBeings(@Nullable MinecraftServer server) {
		HistoryRuntime runtime = HistoryRuntime.current();
		return runtime != null && runtime.server == server ? runtime.madeBeings : null;
	}

	/** One that only left with its chunk or for another level is still somewhere. */
	@Nullable
	private static Entity goneFrom(ServerLevel level, EntityCopy copy) {
		Entity object = copy.object();
		Entity.RemovalReason reason = object != null ? object.getRemovalReason() : null;
		return reason != null && reason.shouldDestroy() && object.level() == level ? object : null;
	}

	/**
	 * Takes a being out for good: nothing that it holds or carries falls.
	 *
	 * @return its items proof against Stands; none of one that is gone already, for whoever took it out has them
	 */
	public static List<ItemStack> takeOut(Entity being) {
		CompoundTag before = being.isRemoved() ? null : EntityCopies.take(being, true);
		if (!being.isRemoved()) {
			remove(being);
		}
		MadeBeings beings = madeBeings(being.getServer());
		if (beings != null) {
			beings.takenOut(being);
		}
		return before != null ? StandProofHistory.looseStacks(before, being.registryAccess()) : List.of();
	}

	private static void remove(Entity being) {
		HistoryRuntime runtime = HistoryRuntime.of(being.getServer());
		boolean guard = runtime != null && !HistoryRuntime.guardingJoins;
		if (guard) {
			runtime.guardJoins(true);
		}
		try {
			EntityWork.takeOut(being);
		}
		finally {
			if (guard) {
				runtime.guardJoins(false);
			}
		}
	}

	/**
	 * The copy's data with what no rewind takes from the being as it is now, if it is one that leaves something.
	 *
	 * @param over gets the items that have no place in it then
	 */
	private static CompoundTag dataToReturn(EntityCopy copy, @Nullable CompoundTag present, boolean proofItemsStay,
			HolderLookup.Provider registries, List<ItemStack> over) {
		CompoundTag data = copy.data().copy();
		if (proofItemsStay) {
			StandProofHistory.turnBack(data, present != null ? present : new CompoundTag(), registries, over);
			if (present != null) {
				AttachmentHistory.keepEntityData(data, present, null);
			}
		}
		return data;
	}
}
