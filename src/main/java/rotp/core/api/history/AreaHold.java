package rotp.core.api.history;

import rotp.core.api.time.TimeImmunities.Rewinder;

/** Whether what an ability has written into the world stands when somebody else rewinds, see {@link AreaHistory#hold}. */
@FunctionalInterface
public interface AreaHold {
	/**
	 * Asked on the server thread for a write of the ability this rule was registered for, the undo of one included, when a
	 * rewind would take it back. It may be asked many times for one rewind and must not change the world; an answer counts
	 * for that rewinder until the tick ends. It is not asked when that ability itself rewinds: its own rewind reaches its
	 * own writes. One that throws is logged once and counts as no.
	 *
	 * @param write    whose it is stands in its label; it may be a write whose undo has been given up since
	 * @param rewinder who rewinds; {@link Rewinder#UNNAMED} if that is not known
	 * @return whether the write stays
	 */
	boolean holds(AreaEntry write, Rewinder rewinder);
}
