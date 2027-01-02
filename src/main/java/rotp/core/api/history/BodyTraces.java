package rotp.core.api.history;

import rotp.core.api.entity.EntityStateRestore;

import net.minecraft.world.entity.LivingEntity;

/**
 * Implemented by the value of a saved attachment that, while a living body has it, puts something on that body which is not
 * saved: a transient attribute modifier, a pose, a flag. A rewind that leaves the body in its level
 * ({@link EntityStateRestore}, Mandom) gives back what is saved, and removes an attachment that the body did not have at that
 * moment. Nobody would take the rest off.
 *
 * <p>An attachment that the body did have then is read anew and not asked: its own tick has to follow the new value.</p>
 */
public interface BodyTraces {

	/**
	 * The body is put back to a moment before it had this. Take off what this put there, and only that: effects and saved
	 * modifiers go back by themselves. Called right before this is removed, and before the body reads the health and effects
	 * of that moment; a second call does nothing more. Server side.
	 *
	 * @param body the body this is on, never null. It may be the new body of a player who is just coming back, which has
	 *             nothing of it on
	 */
	void onBodyPutBack(LivingEntity body);
}
