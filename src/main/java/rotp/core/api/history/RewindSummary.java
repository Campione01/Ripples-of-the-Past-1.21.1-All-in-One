package rotp.core.api.history;

import java.util.List;
import java.util.Objects;

/**
 * What one whole-world rewind touched. Counts of the staged plan; after the commit they are what was done.
 *
 * @param blocksRestored         blocks written back in loaded chunks
 * @param chunksPatchedLater     unloaded chunks that got a pending patch
 * @param blockEntitiesRestored  block entities replaced by the mark's
 * @param blockEntitiesSkipped   block entities that came back in no way: each was left out with its block, and what it
 *                               held lies there or stayed in it
 * @param entitiesRemoved        entities that appeared after the mark
 * @param entitiesReloaded       changed entities put back: re-created from the mark's data, or given it where the type
 *                               cannot be made from data alone
 * @param entitiesReturned       entities put back that were gone
 * @param entitiesUnchanged      entities whose saved data equals the mark's
 * @param entitiesLeft           entities left as they are (untouched by request, held by a time stop that goes on,
 *                               outside the range of the session, or of a type that could not be put back)
 * @param playersRestored        online players restored
 * @param playersLater           offline players whose marked data waits for their login or the next world save
 * @param savedDataRestored      world saved data and level attachments restored
 * @param savedDataSkipped       names of changed world saved data left as they are, each with its reason
 */
public record RewindSummary(
		int blocksRestored,
		int chunksPatchedLater,
		int blockEntitiesRestored,
		int blockEntitiesSkipped,
		int chunkAttachmentsRestored,
		int entitiesRemoved,
		int entitiesReloaded,
		int entitiesReturned,
		int entitiesUnchanged,
		int entitiesLeft,
		int playersRestored,
		int playersLater,
		int savedDataRestored,
		List<String> savedDataSkipped,
		long stageNanos,
		long applyNanos) {

	public static final RewindSummary NOTHING =
			new RewindSummary(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of(), 0L, 0L);

	public RewindSummary {
		savedDataSkipped = List.copyOf(Objects.requireNonNull(savedDataSkipped, "savedDataSkipped"));
	}
}
