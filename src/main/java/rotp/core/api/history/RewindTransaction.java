package rotp.core.api.history;

import rotp.core.api.rollback.AtomicRollbackJournal;

/**
 * One staged whole-world rewind. Staging changed nothing. The apply and its inverse are one entry of the core's
 * {@link AtomicRollbackJournal}, so a caller with steps of its own puts that entry beside them: a later step that
 * fails rolls the world back too. After the caller's whole journal has applied it calls {@link #commit()}.
 */
public interface RewindTransaction {

	/** Whether the rewind was staged; if not, {@link #refusal()} says why and the entry does nothing. */
	boolean ready();

	HistoryRefusal refusal();

	/** The apply and the inverse. Each runs at most once. */
	AtomicRollbackJournal.Entry asJournalEntry(String id);

	/**
	 * Makes an applied rewind final: what unloaded chunks and offline players still need is stored with the world, the
	 * session's journal starts again from the mark, and the rewind's events are posted. Does nothing unless the entry
	 * was applied and not rolled back.
	 */
	void commit();

	/**
	 * For a caller with no steps of its own: applies the entry, and commits if it applied.
	 *
	 * @return whether the world is at the mark now; false means it is as it was before
	 */
	boolean run();

	boolean applied();

	boolean committed();

	RewindSummary summary();
}
