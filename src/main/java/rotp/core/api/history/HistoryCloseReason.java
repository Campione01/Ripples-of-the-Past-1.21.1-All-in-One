package rotp.core.api.history;

/**
 * Why a history session ended. A session that ended keeps nothing in memory.
 */
public enum HistoryCloseReason {
	/** The add-on that opened it closed it. */
	EXPLICIT,
	/** Its owner logged out. */
	OWNER_LOGOUT,
	/** Its cap was reached: the memory of the whole-world sessions, or a ranged session's block count. */
	BUDGET,
	/** A world-scale change it cannot be rewound across ({@link WorldHistory#barrier}). */
	BARRIER,
	/**
	 * A session with an earlier mark rewound the whole world, or its square of chunks with this session's owner: this
	 * session's mark lies in a future that is gone.
	 */
	MARK_UNDONE,
	/** A level it had sampled was unloaded while the server kept running. */
	LEVEL_UNLOADED,
	/** Its mark could not be sampled. */
	FAILED,
	SERVER_STOPPING
}
