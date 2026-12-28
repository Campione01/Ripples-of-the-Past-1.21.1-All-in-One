package rotp.core.subsystems.history.copy;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * An entity's saved data, written and read by the game's own routine but with a failure of its type kept apart. The game
 * makes a crash report of such a failure, and each report asks the machine for all its hardware: a mark would stand still
 * for every such creature. Server thread.
 */
public final class OwnData {
	@Nullable private static Entity being;
	private static boolean commonOnly;
	@Nullable private static Throwable failure;

	private OwnData() {}

	/** Whether the call of this entity's own part is made in {@link #run} just now, and not by the game. */
	public static boolean watches(Entity entity) {
		return being != null && (being == entity || being.hasIndirectPassenger(entity));
	}

	public static void run(Entity entity, Runnable ownPart) {
		if (entity != being) {
			// the game saves riders with what they ride; each is a copy of its own and tells of its failure there
			ForeignCode.run(ownPart, error -> {});
		}
		else if (!commonOnly) {
			ForeignCode.run(ownPart, error -> failure = error);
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
	private static Throwable watching(Entity entity, boolean common, Runnable work) {
		Entity outerBeing = being;
		boolean outerCommonOnly = commonOnly;
		Throwable outerFailure = failure;
		being = entity;
		commonOnly = common;
		failure = null;
		try {
			ForeignCode.run(work, error -> failure = error);
			return failure;
		}
		finally {
			being = outerBeing;
			commonOnly = outerCommonOnly;
			failure = outerFailure;
		}
	}
}
