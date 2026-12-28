package rotp.core.api.control;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * What a kind of creature does with the right button while somebody steers it from inside (Hierophant Green's puppet), in
 * place of its weapon, its hands and its own way of fighting: a creeper swells, an enderman steps to where one looks.
 * Without one, a creature uses what the core finds out about it, so only a kind with a move of its own needs this.
 * <p>
 * All calls come on the server thread and only while the creature may act (not stunned, held, paused or in stopped time).
 */
public interface CreatureSpecialMove {

	enum Step {
		/** Go on asking every tick while the button is held. */
		GOES_ON,
		/** The move is made: the creature rests for {@link #restTicks} before the next one. */
		DONE,
		/** Nothing happened, so nothing has to rest; the button has to be pressed again. */
		NOTHING
	}

	/**
	 * Every tick while the button is held, first in the tick it goes down.
	 *
	 * @param guide who steers the creature; tell them why when nothing can happen
	 * @param heldTicks how long the button is held, 0 at first
	 */
	Step hold(Mob body, LivingEntity guide, int heldTicks);

	/** Once for every press that was held: the button is up, the creature may no longer act, or nobody steers it now. */
	default void release(Mob body, LivingEntity guide) {}

	/** Ticks between {@link Step#DONE} and the next move, shown to the guide at the crosshair. */
	default int restTicks(Mob body) {
		return 0;
	}

	/**
	 * Adds a move at mod setup. The one registered last is asked first, so an add-on may give a kind of the core another.
	 *
	 * @throws IllegalStateException when the id is already taken
	 */
	static void register(ResourceLocation id, Predicate<Mob> bodies, CreatureSpecialMove move) {
		CreatureSpecialMoves.register(id, bodies, move);
	}

	/** The move of this creature, null for one without any. */
	@Nullable
	static CreatureSpecialMove of(Mob body) {
		return CreatureSpecialMoves.of(body);
	}
}
