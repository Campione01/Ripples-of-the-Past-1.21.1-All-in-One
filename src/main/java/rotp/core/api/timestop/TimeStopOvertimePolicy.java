package rotp.core.api.timestop;

import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.world.entity.LivingEntity;

/** A Stand-scoped purchase of one additional segment of an active time stop. */
@FunctionalInterface
public interface TimeStopOvertimePolicy {
	int EXTENSION_TICKS = 20;

	/**
	 * A side-effect-free check at the committed cast's start. Only eligible casts
	 * can buy overtime and defer their natural resume audio until they end. See
	 * {@link TimeStopState#getCommittedStartingAbility(int)} for the exact starter.
	 */
	default boolean eligibleAtStart(LivingEntity owner, TimeStopState.Instance initial) {
		return true;
	}

	/**
	 * Called on the server at most once per natural expiry, after the owner's
	 * normal tick cost has been settled. {@code expiring} has zero ticks left
	 * and includes the tick just completed. {@code priorExtensions} counts
	 * successful purchases in this activation, including before a temporary
	 * suspension.
	 *
	 * <p>Return true after paying for the next segment. Return false without
	 * payment to end the stop. The core manages the time-stop lifecycle and
	 * the prepaid segment's movement and duration.</p>
	 */
	boolean payForExtension(LivingEntity owner, TimeStopState.Instance expiring, int priorExtensions);
}
