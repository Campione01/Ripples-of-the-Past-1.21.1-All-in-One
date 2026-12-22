package rotp.core.subsystems.entity_puppetcontrol.mob;

import javax.annotation.Nullable;

import net.minecraft.world.phys.HitResult;

/** One of the things a steered creature may do with the right button; {@link MobButtons} asks them in their order. */
interface RightButtonWay {

	/**
	 * Whether this is what the creature does with this press; what it does at once is then already done.
	 *
	 * @param aimed what its guide saw in the crosshair, not yet checked; null when that is gone
	 */
	boolean press(@Nullable HitResult aimed);

	/** Every tick while the button is held, from the tick after the press on. */
	void hold(int heldTicks);

	/** @param acts false when something keeps the creature from acting: then it lets go without a last deed */
	void release(boolean acts);
}
