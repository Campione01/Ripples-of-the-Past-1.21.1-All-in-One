package rotp.core.subsystems.history.apply;

import java.util.Map;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;

import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;

import rotp.core.api.history.EntityCopy;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.pending.PendingStore;

import net.minecraft.world.entity.Entity;

/**
 * What became of the beings that copies were taken of. One that nobody saw end may wait in an unloaded chunk: if another
 * was made for its copy, the stored one may not load any more. Server thread.
 */
public final class MadeBeings {

	private static final class Made {
		@Nullable private final Entity former;
		private final boolean mayBeStored;
		@Nullable private final Long itemsBackFrom;
		private boolean entered;

		private Made(@Nullable Entity former, boolean mayBeStored, @Nullable Long itemsBackFrom) {
			this.former = former;
			this.mayBeStored = mayBeStored;
			this.itemsBackFrom = itemsBackFrom;
		}
	}

	private final HistoryRuntime runtime;
	/** A former object of a being, and the one that took its place. */
	// by identity, as weak keys are: an add-on may give a new object the number of the former one, and then the two are equal
	private final Map<Entity, Entity> goesOnAs = new MapMaker().weakKeys().makeMap();
	/** Those of this tick, in their order: until it is over a step that brought one in may be taken back. */
	private final Reference2ObjectLinkedOpenHashMap<Entity, Made> made = new Reference2ObjectLinkedOpenHashMap<>();

	public MadeBeings(HistoryRuntime runtime) {
		this.runtime = runtime;
	}

	/** Whether the being of the copy is known to have ended. */
	boolean hasEnded(EntityCopy copy) {
		Entity source = copy.source();
		Entity.RemovalReason reason = source != null ? latest(source).getRemovalReason() : null;
		return reason != null && reason.shouldDestroy();
	}

	private Entity latest(Entity object) {
		Entity latest = object;
		for (Entity next = goesOnAs.get(latest); next != null; next = goesOnAs.get(latest)) {
			latest = next;
		}
		return latest;
	}

	/**
	 * A being was made for a copy, and is not in its level yet.
	 *
	 * @param former        the object the copy was taken of, if it is at hand; the being itself if it is that one
	 * @param itemsBackFrom the stamp in the copy, if the being got the items proof against Stands of the copy too
	 */
	void made(Entity being, @Nullable Entity former, boolean mayBeStored, @Nullable Long itemsBackFrom) {
		if (made.isEmpty()) {
			runtime.finishThisTick(this::settle);
		}
		made.put(being, new Made(former, mayBeStored, itemsBackFrom));
	}

	void entered(Entity being) {
		Made of = made.get(being);
		if (of != null) {
			of.entered = true;
			runtime.finishThisTick(this::settle);
		}
	}

	/** It is out again. If that is in the tick it was made in, the one that may be stored is the only one, as before. */
	void takenOut(Entity being) {
		made.remove(being);
	}

	/** @param now the object that is the being from now on; the former one itself if that one is back */
	void replaced(Entity former, Entity now) {
		Made of = made.remove(former);
		if (of != null) {
			made.put(now, of);
		}
		link(former, now);
	}

	private void link(Entity former, Entity now) {
		Entity last = latest(former);
		goesOnAs.remove(now);
		if (last != now) {
			goesOnAs.put(last, now);
		}
	}

	private void settle() {
		made.forEach((being, of) -> {
			if (of.entered) {
				if (of.former != null) {
					link(of.former, being);
				}
				PendingStore store = PendingStore.global(runtime.server);
				if (of.mayBeStored) {
					store.addTombstone(being.getUUID(), EntityImages.stampOf(being));
				}
				if (of.itemsBackFrom != null) {
					store.itemsAreBack(being.getUUID(), of.itemsBackFrom, EntityImages.stampOf(being));
				}
			}
		});
		made.clear();
	}
}
