package rotp.core.api.history;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What writing a place would do now. Making a plan changes nothing and may be done at any time on the server thread; it
 * describes the moment it was made in.
 */
public interface AreaPlan {
	/** Is told of one block that would change. */
	@FunctionalInterface
	interface BlockVisitor {
		/**
		 * @param now  what is there
		 * @param then what would be there after the write
		 */
		void visit(BlockPos pos, BlockState now, BlockState then);
	}

	/** {@link AreaRefusal#NONE}, or why this cannot be written now. */
	AreaRefusal refusal();

	/** What would change; {@link AreaCounts#NONE} for a refused plan. */
	AreaCounts counts();

	default boolean ready() {
		return refusal() == AreaRefusal.NONE;
	}

	/**
	 * For a plan of {@link AreaHistory#planMoment}: how far back the moment lies that the place goes to, in server ticks before
	 * the plan was made. It is what was asked for or a little more, since not every tick is kept. 0 for any other plan.
	 */
	default int ticksAgo() {
		return 0;
	}

	/**
	 * Goes through every block that would change now, chunk by chunk, for an ability that shows what is about to happen.
	 * A block that stays and would hold something else is not one of them. The place is looked at again for it, which
	 * takes as long as making the plan did.
	 *
	 * @return {@link AreaRefusal#NONE}, or why the place could not be written now; then nothing was visited
	 */
	AreaRefusal visitBlocks(BlockVisitor visitor);

	/**
	 * Writes the place in this tick, wholly or not at all. Runs only from {@link WorldHistory#runAtSafePoint}. Open
	 * containers in and around the place are closed first and the place is looked at again, so the plan cannot be out of
	 * date; the result says what was really changed.
	 *
	 * <p>Until the piece of safe-point work ends, {@link AreaHistory#takeBack} can still undo it exactly. Then the
	 * write stands: its neighbours and the clients hear of it, and it is saved with the world.</p>
	 *
	 * <p>A plan is good for one write, also if that was taken back.</p>
	 *
	 * @param label for the undo of a write only the id counts: nothing of an undo is listed
	 */
	AreaWritten write(AreaLabel label);
}
