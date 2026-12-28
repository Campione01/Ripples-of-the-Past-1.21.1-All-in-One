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

	/**
	 * The request this rewind goes by: the caller's, and if that respects {@link rotp.core.api.time.TimeImmunities}
	 * with everybody among the untouched whom a rule leaves out at this mark. For whoever goes on with the same beings
	 * after the rewind. The caller's own if the rewind was refused.
	 */
	RewindRequest request();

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
	 * @return whether the rewind committed. On failure, inspect {@link #status()} before assuming the world is intact.
	 */
	boolean run();

	boolean applied();

	boolean committed();

	/** Inverse failure means at least one attempted change could not be confirmed undone. */
	enum Status {
		REFUSED, READY, APPLIED, COMMITTED, ROLLED_BACK, INVERSE_FAILED
	}

	/** Also reports recovery when the caller used this rewind as one entry of a larger journal. */
	default Status status() {
		if (committed()) {
			return Status.COMMITTED;
		}
		if (applied()) {
			return Status.APPLIED;
		}
		return ready() ? Status.READY : Status.REFUSED;
	}

	RewindSummary summary();
}
