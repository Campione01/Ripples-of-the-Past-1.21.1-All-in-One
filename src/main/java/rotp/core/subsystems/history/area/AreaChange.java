package rotp.core.subsystems.history.area;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.history.AreaCounts;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;

/**
 * A finished plan: what differs, on loaded chunks. True only for the moment it was made in.
 *
 * @param fills   what blocks will hold, made and ready to be put
 * @param written whether a cell is written: whatever it was about to do goes with it
 * @param settled whether a cell will belong to the same state of the place as the cells written; between two such cells
 *                nothing has to be asked whether it can stand like this
 * @param handout what changes in players' bags with it
 * @param rewind  what comes with it if the place goes back to a moment of its recent past; null for any other write
 */
record AreaChange(AreaChunks chunks, AreaDelta delta, List<AreaCopies.Made> fills, Predicate<BlockPos> written,
		Predicate<BlockPos> settled, AreaCounts counts, AreaGifts.Handout handout, @Nullable Rewind rewind) {

	record PlayerChange(UUID uuid, EntityImage before, EntityImage after) {}

	/**
	 * @param tick      the moment, in the trail's own count
	 * @param gameTime  when that was
	 * @param players   the players who are put back together with the place
	 * @param standsOut those of the creatures and players who come or are put back, whose Stand was out then
	 * @param kept      of those who come back, the data attachments a rewind leaves alone, as they were when they ended
	 * @param letOut    those who come only because the hive or the shoulder they were on goes back without them: they stand
	 *                  where nobody stood then
	 * @param staying   everybody around who does not go back
	 * @param turnedBack by the id under which a creature that has turned since comes back, the one it had last
	 * @param isAgain   whether such a write is made a second time, see {@link SecondWriting}: the abilities of time were told
	 *                  when it was made first, and beside what it changes stands something else now than stood there then
	 */
	record Rewind(long tick, long gameTime, List<PlayerChange> players, Set<UUID> standsOut, Map<UUID, TagBytes> kept,
			Set<UUID> letOut, Set<UUID> staying, Map<UUID, UUID> turnedBack, boolean isAgain) {
		/** Of a second writing. It has no moment in the trail, and nobody it concerns has to be told who stays. */
		static Rewind again(long gameTime, List<PlayerChange> players, Set<UUID> standsOut, Map<UUID, TagBytes> kept) {
			return new Rewind(0L, gameTime, players, standsOut, kept, Set.of(), Set.of(), Map.of(), true);
		}
	}

	boolean isEmpty() {
		return delta.isEmpty() && players().isEmpty();
	}

	AreaChange with(AreaGifts.Handout other) {
		return new AreaChange(chunks, delta, fills, written, settled, counts, other, rewind);
	}

	List<PlayerChange> players() {
		return rewind != null ? rewind.players() : List.of();
	}

	Set<UUID> standsOut() {
		return rewind != null ? rewind.standsOut() : Set.of();
	}

	/** Null if nothing is known of them. */
	@Nullable
	TagBytes keptOf(UUID being) {
		return rewind != null ? rewind.kept().get(being) : null;
	}
}
