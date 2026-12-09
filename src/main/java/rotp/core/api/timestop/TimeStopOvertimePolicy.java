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
	 * A side-effect-free forecast of {@link #payForExtension} for the next segment: would the owner pay for it with what the owner
	 * has now? The server asks it each time it sends the stop to the clients (the start, each extension, a player who joins), and
	 * a client keeps the stop's picture past its end, for the packet that extends it, only when this says the stop will be extended.
	 * The owner's means can change before the stop runs out; a wrong answer then changes the picture only, never what is bought.
	 * A stop its owner ended by hand, or that the core will not extend, is not asked about.
	 *
	 * <p>{@code segment} is the stop as it is sent, with the ticks it has left; {@code priorExtensions} is as for
	 * {@link #payForExtension}. The default says yes: the core cannot tell whether a policy that does not forecast will pay, and a
	 * client that waits for an extension that does not come loses five ticks of its picture at the end of the stop, where one that
	 * does not wait for an extension that does come sees the stop gone for a tick at every boundary.</p>
	 */
	default boolean canPayForExtension(LivingEntity owner, TimeStopState.Instance segment, int priorExtensions) {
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
