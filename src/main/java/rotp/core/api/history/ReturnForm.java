package rotp.core.api.history;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;

/**
 * How somebody comes back with a whole-world rewind if it is not to be just as they were at the mark, see
 * {@link RewindRequest#returningAs}. Server thread.
 */
@FunctionalInterface
public interface ReturnForm {
	/**
	 * Asked once, while the rewind is staged, for each player, here or away, and each creature and thing of the mark that
	 * goes back. Not for whoever the rewind leaves untouched, nor for what lies in an unloaded chunk just as it was at the
	 * mark. It changes nothing in the world; if it throws, nothing is rewound.
	 *
	 * <p>Place, level, seat and UUID are the mark's: leave them alone. Attachments that no rewind touches
	 * ({@link HistoryPreservation}) are those of now whatever it gives. What a player had on the cursor, in a grid and in
	 * the hands of their Stand is in the forms too, but not in the file of one who is away.</p>
	 *
	 * @param then as saved at the mark, or as it crossed the border of a square later, without a Stand or disc that somebody
	 *             who stays has by now. A copy: it may be changed and given back
	 * @param now  as saved right before the rewind, a copy as well. Null if it is dead or out of memory, a creature stored
	 *             with its chunk too, or if the file of a player who is away cannot be read
	 * @return what it comes back with, never null
	 */
	CompoundTag of(UUID id, CompoundTag then, @Nullable CompoundTag now);
}
