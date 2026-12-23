package rotp.core.subsystems.history.area;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import rotp.core.api.history.AreaCounts;
import rotp.core.subsystems.history.image.EntityImage;

import net.minecraft.core.BlockPos;

/**
 * A finished plan: what differs, on loaded chunks. True only for the moment it was made in.
 *
 * @param fills     what the blocks that come will hold, made and ready to be put
 * @param players   players who are put back together with the place
 * @param standsOut those of the creatures and players who come or are put back, whose Stand is out then
 * @param written   whether a cell is written: whatever it was about to do goes with it
 * @param settled   whether a cell will belong to the same state of the place as the cells written; between two such
 *                  cells nothing has to be asked whether it can stand like this
 */
record AreaChange(AreaChunks chunks, AreaDelta delta, List<AreaCopies.Made> fills, List<PlayerChange> players,
		Set<UUID> standsOut, Predicate<BlockPos> written, Predicate<BlockPos> settled, AreaCounts counts) {

	record PlayerChange(UUID uuid, EntityImage before, EntityImage after) {}

	boolean isEmpty() {
		return delta.isEmpty() && players.isEmpty();
	}
}
