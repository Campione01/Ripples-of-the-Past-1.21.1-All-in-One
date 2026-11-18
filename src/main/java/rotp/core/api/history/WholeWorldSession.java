package rotp.core.api.history;

/**
 * A session that can put the whole world back to its mark: every level, every player, and the saved data on blocks,
 * block entities, entities, players and chunks. Terrain generated after the mark stays.
 */
public interface WholeWorldSession extends HistorySession {

	/**
	 * Stages a rewind to the mark. It changes nothing. Call it from {@link WorldHistory#runAtSafePoint}: outside a safe
	 * point the transaction is refused.
	 */
	RewindTransaction prepareRewind(RewindRequest request);
}
