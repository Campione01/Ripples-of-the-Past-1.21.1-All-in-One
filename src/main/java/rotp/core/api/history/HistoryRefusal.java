package rotp.core.api.history;

/**
 * Why the history service did not open a session or did not prepare a rewind. Nothing in the world was changed.
 */
public enum HistoryRefusal {
	NONE,
	/** The server setting that turns the whole-world rewind off. */
	DISABLED,
	NOT_SERVER_THREAD,
	SERVER_UNAVAILABLE,
	/** As many whole-world sessions are open as the server allows. */
	SESSION_LIMIT,
	/** More entities are loaded than a whole-world session may sample. */
	ENTITY_LIMIT,
	/** The sample would not fit the memory cap. */
	BUDGET,
	SESSION_CLOSED,
	/** The session's sample is taken at the end of the tick it was opened in. */
	SESSION_NOT_SAMPLED,
	/** A whole-world rewind replaces players and entities, so it runs only from {@link WorldHistory#runAtSafePoint}. */
	NOT_AT_SAFE_POINT,
	REWIND_IN_PROGRESS,
	/** A chain has no checkpoint as old as its depth yet: it began, or last rewound, less than that long ago. */
	NO_CHECKPOINT
}
