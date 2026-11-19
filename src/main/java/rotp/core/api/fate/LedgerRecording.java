package rotp.core.api.fate;

import java.util.UUID;

import net.minecraft.resources.ResourceLocation;

/**
 * A ledger being written: from a landing on, the change nodes of the creatures and players in its reach. It lives in
 * memory, in this server process only.
 */
public interface LedgerRecording {

	/** How much of its detail a recording still keeps under the memory cap of the ledgers. */
	enum Detail {
		FULL,
		/** Over the cap once: the clips went, and no node gets one any more. */
		NO_CLIPS,
		/** Still over the cap: nothing more is recorded. The fate of this span ends at its last node. */
		STOPPED
	}

	UUID id();

	ResourceLocation source();

	boolean open();

	/** Ticks since the landing. */
	int offset();

	int nodes();

	long bytes();

	Detail detail();

	/**
	 * The nodes since the landing, to be handed to {@link FateLedger#apply} after the rewind. The recording then waits,
	 * so that nothing the rewind itself does becomes a node: it starts again, empty, when its session's next rewind
	 * lands, or at {@link #restart()}.
	 */
	Ledger cut();

	/** The rewind the recording was cut for did not happen: it goes on from where it was, with the nodes it has. */
	void resume();

	/** A new landing is now: the recording starts again, empty. */
	void restart();

	void close();
}
