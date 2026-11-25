package rotp.core.api.creature;

/** The kind of an order, which decides how orders of a creature live side by side. */
public enum OrderGroup {
	/** Where it is: one at a time; a new one replaces the old (Go to pushes it down and gives it back on arrival). */
	MOVEMENT,
	/** What it fights: one at a time. */
	TARGET,
	/** How it picks fights: one at a time. */
	STANCE,
	/** Any number at once (venom, frenzy...). */
	MODIFIER,
	/** Acts at birth only. */
	BIRTH,
	/** Runs once and is not kept (Recall, Clear). */
	INSTANT;

	/** Whether a creature holds one order of this group at most. */
	public boolean isExclusive() {
		return this == MOVEMENT || this == TARGET || this == STANCE;
	}
}
