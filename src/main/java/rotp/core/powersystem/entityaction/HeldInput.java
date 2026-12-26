package rotp.core.powersystem.entityaction;

import net.minecraft.world.entity.LivingEntity;

public interface HeldInput {
	void onKeyRelease(LivingEntity user);

	/**
	 * Called instead of {@link #onKeyRelease} when the key is let go of, or the hold is interrupted, while the release
	 * may not take effect (a time stop holds the user, or his own time stands still): undo what the press set up,
	 * without the release's effect.
	 */
	default void onKeyReleaseBlocked(LivingEntity user) {}

	/**
	 * Called instead of {@link #onKeyRelease} when the hold is interrupted, by an enemy too, while the key may still be
	 * down: the same as a release, unless what a release sets off must be the user's own doing. Server side.
	 */
	default void onKeyInterrupted(LivingEntity user) {
		onKeyRelease(user);
	}
}
