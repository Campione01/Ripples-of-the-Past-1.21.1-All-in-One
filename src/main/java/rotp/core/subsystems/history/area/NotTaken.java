package rotp.core.subsystems.history.area;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import net.minecraft.core.BlockPos;

/**
 * What a write has to do without: when it was tried, the game or a mod that has a say in it did not take it, or its plan
 * found no place for what lies there now. A try was taken back whole, and the place is planned and written once more with
 * these left as they are, so that a plan still says exactly what is written, and an inverse may count on everything it
 * takes back.
 */
final class NotTaken {
	/** A try finds everything of one kind, the blocks or the creatures; a rule that changes its mind may ask for more. */
	private static final int MOST_TRIES = 4;

	private final Set<UUID> beings = new HashSet<>();
	private final LongSet cells = new LongOpenHashSet();
	private int tries;

	boolean contains(UUID being) {
		return beings.contains(being);
	}

	boolean contains(BlockPos pos) {
		return cells.contains(pos.asLong());
	}

	boolean isEmpty() {
		return beings.isEmpty() && cells.isEmpty();
	}

	/** @return whether that is new */
	boolean leave(BlockPos pos) {
		return cells.add(pos.asLong());
	}

	/** @return whether that is new */
	boolean leave(UUID being) {
		return beings.add(being);
	}

	/**
	 * Adds what a failed write was refused.
	 *
	 * @return whether another try is worth it
	 */
	boolean add(AreaWrite failed) {
		boolean more = beings.addAll(failed.beingsNotTaken()) | cells.addAll(failed.cellsNotTaken());
		return more && ++tries < MOST_TRIES;
	}
}
