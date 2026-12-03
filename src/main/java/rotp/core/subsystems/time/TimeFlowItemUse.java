package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

/** Implemented by LivingEntity: its item use as a time-flow field advances it. */
@ApiStatus.Internal
public interface TimeFlowItemUse {
	/**
	 * The partial tick a first-person transform reads in place of the frame's, so that the use it draws from the
	 * remaining use ticks runs on without a step at the entity's rate. The frame's own at rate 1.
	 */
	float jojo_ripples$itemUsePartialTick(float partialTick);
}
