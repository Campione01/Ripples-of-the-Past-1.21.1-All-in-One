package rotp.core.api.history;

/**
 * What writing a place would do now. Making a plan changes nothing and may be done at any time on the server thread; it
 * describes the moment it was made in.
 */
public interface AreaPlan {
	/** {@link AreaRefusal#NONE}, or why this cannot be written now. */
	AreaRefusal refusal();

	/** What would change; {@link AreaCounts#NONE} for a refused plan. */
	AreaCounts counts();

	default boolean ready() {
		return refusal() == AreaRefusal.NONE;
	}

	/**
	 * Writes the place in this tick, wholly or not at all. Runs only from {@link WorldHistory#runAtSafePoint}. Open
	 * containers in and around the place are closed first and the place is looked at again, so the plan cannot be out of
	 * date; the result says what was really changed.
	 *
	 * <p>Until the piece of safe-point work ends, {@link AreaHistory#takeBack} can still undo it exactly. Then the
	 * write stands: its neighbours and the clients hear of it, and it is saved with the world.</p>
	 *
	 * <p>A plan is good for one write, also if that was taken back.</p>
	 *
	 * @param label for the undo of a write only the id counts: nothing of an undo is listed
	 */
	AreaWritten write(AreaLabel label);
}
