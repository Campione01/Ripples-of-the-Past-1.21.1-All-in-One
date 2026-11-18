package rotp.core.api.history;

/**
 * What a session holds right now. Bytes are serialized NBT bytes as stored, plus a fixed cost per journalled block.
 */
public record HistoryUsage(
		long bytes,
		int journalledBlocks,
		int entities,
		int blockEntities,
		int players,
		int chunks,
		int savedData) {

	public static final HistoryUsage EMPTY = new HistoryUsage(0L, 0, 0, 0, 0, 0, 0);
}
