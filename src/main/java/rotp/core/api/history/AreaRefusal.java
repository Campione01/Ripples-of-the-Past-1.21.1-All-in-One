package rotp.core.api.history;

/** Why a place is not noted, planned or written. Unless the reason says otherwise the world was not changed. */
public enum AreaRefusal {
	NONE,
	NOT_SERVER_THREAD,
	SERVER_UNAVAILABLE,
	/** There is no note or no write with this id, or no longer. */
	UNKNOWN_ID,
	/** Its file is damaged, or was written by another version of the game. */
	UNREADABLE,
	/** Its dimension does not exist on this server now. */
	LEVEL_MISSING,
	/** A chunk of the place is not loaded, or its creatures have not been read yet. {@link AreaHistory#fetch} asks for them. */
	NOT_LOADED,
	/** Nothing is known of the place that far back; {@link AreaHistory#rememberedTicks} says how far it goes. */
	NOT_REMEMBERED,
	/** So much lives and changes around there that its past is not kept. It is tried again half a minute later. */
	TOO_MUCH_THERE,
	/** The place already is what it would become. */
	NOTHING_TO_CHANGE,
	/** A write replaces entities and players, so it runs only from {@link WorldHistory#runAtSafePoint}. */
	NOT_AT_SAFE_POINT,
	/**
	 * A rewind is running, the same piece of safe-point work has written a place already, or after a start the writes of
	 * the last run are still being looked through. Ask again a tick later.
	 */
	WRITE_IN_PROGRESS,
	/** The plan was written already, or a write or a note with this id exists. */
	ALREADY_WRITTEN,
	/** It failed and everything it had done was taken back; the log says why. */
	FAILED,
	/** It failed and some of what it had done could not be taken back; the log says what. */
	FAILED_IN_PART
}
