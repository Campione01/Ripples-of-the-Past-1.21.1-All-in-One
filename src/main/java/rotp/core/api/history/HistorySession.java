package rotp.core.api.history;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * One open history of the world, held in memory by the core for the add-on that opened it. It lives in this server
 * process only: a server stop ends it.
 */
public interface HistorySession {

	enum State {
		/** Opened this tick; its sample is taken at the end of the tick. */
		OPENING,
		OPEN,
		CLOSED
	}

	UUID id();

	/** The ability it belongs to, e.g. rotp_zkq:bites_the_dust. */
	ResourceLocation source();

	@Nullable
	UUID owner();

	State state();

	/** Null while the session is not closed. */
	@Nullable
	HistoryCloseReason closeReason();

	/** The Overworld's game time at the mark; -1 before the sample is taken. */
	long markGameTime();

	HistoryUsage usage();

	/** Ends the session and frees everything it holds. A second call does nothing. */
	void close();
}
