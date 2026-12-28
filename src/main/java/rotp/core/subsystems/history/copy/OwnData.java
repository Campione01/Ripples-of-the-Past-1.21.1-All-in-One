package rotp.core.subsystems.history.copy;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * An entity's saved data, written and read by the game's own routine but with a failure of its type kept apart. The game
 * makes a crash report of such a failure, and each report asks the machine for all its hardware: a mark would stand still
 * for every such creature. The game saves and reads entities on other threads too, a generated chunk's for one: each thread
 * sees only the call it has made here itself.
 */
public final class OwnData {
	private static final ThreadLocal<Call> CURRENT = new ThreadLocal<>();

	private static final class Call {
		private final Entity being;
		private final boolean commonOnly;
		@Nullable private Throwable failure;

		private Call(Entity being, boolean commonOnly) {
			this.being = being;
			this.commonOnly = commonOnly;
		}
	}

	private OwnData() {}

	/** Whether the call of this entity's own part is made in {@link #run} just now, and not by the game. */
	public static boolean watches(Entity entity) {
		Call call = CURRENT.get();
		return call != null && (call.being == entity || call.being.hasIndirectPassenger(entity));
	}

	public static void run(Entity entity, Runnable ownPart) {
		Call call = CURRENT.get();
		if (call == null || entity != call.being) {
			// the game saves riders with what they ride; each is a copy of its own and tells of its failure there
			ForeignCode.run(ownPart, error -> {});
		}
		else if (!call.commonOnly) {
			ForeignCode.run(ownPart, error -> call.failure = error);
		}
	}

	/** @return what went wrong, null if nothing did; what was written before that is in the tag */
	@Nullable
	static Throwable write(Entity entity, CompoundTag into) {
		return watching(entity, false, () -> entity.saveWithoutId(into));
	}

	/**
	 * @param commonOnly only what every entity has: place, motion, name, flags, tags
	 * @return what went wrong, null if nothing did
	 */
	@Nullable
	static Throwable read(Entity entity, CompoundTag from, boolean commonOnly) {
		return watching(entity, commonOnly, () -> entity.load(from));
	}

	@Nullable
	private static Throwable watching(Entity entity, boolean commonOnly, Runnable work) {
		Call outer = CURRENT.get();
		Call call = new Call(entity, commonOnly);
		CURRENT.set(call);
		try {
			ForeignCode.run(work, error -> call.failure = error);
			return call.failure;
		}
		finally {
			if (outer == null) {
				CURRENT.remove();
			}
			else {
				CURRENT.set(outer);
			}
		}
	}
}
