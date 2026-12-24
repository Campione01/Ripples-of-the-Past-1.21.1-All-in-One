package rotp.core.api.history;

import javax.annotation.Nullable;

/**
 * A rolling chain of checkpoints: at any moment the world can be put back to a state at least the chain's depth old,
 * with no mark set beforehand. The chain takes a checkpoint (a whole-world mark) every step and drops the ones it no
 * longer needs. While nobody needs it ({@link ChainRequest#neededBy()}) it holds nothing and costs nothing.
 *
 * <p>Ages are counted in the world's own time: a whole-world rewind sets that clock back with the world.</p>
 */
public interface ChainSession extends HistorySession {

	/** Whether somebody needs the chain right now, so that it takes checkpoints. */
	boolean running();

	int checkpoints();

	/** Whether a checkpoint at least the depth old exists. */
	boolean canRewind();

	/**
	 * How far back a rewind would land now, in ticks of the world's own time: the age of the newest checkpoint that is
	 * at least the depth old. -1 while there is none. The moment of now comes round again that many ticks after the
	 * rewind.
	 */
	int landingAge();

	/**
	 * The game time, in ticks, of the checkpoint a rewind would land on now. -1 while there is none. No rewind sets game
	 * time back, so after one this can lie further back than {@link #landingAge()} ticks: whether something came after
	 * the checkpoint is a question for this one.
	 */
	long landingGameTime();

	/**
	 * Stages a rewind to the newest checkpoint at least the depth old, as {@link WholeWorldSession#prepareRewind}.
	 * Refused with {@link HistoryRefusal#NO_CHECKPOINT} while there is none, and with
	 * {@link HistoryRefusal#SESSION_LIMIT} while as many whole-world sessions are open as the server allows: the
	 * checkpoint the world lands on becomes one ({@link #takeLanding()}).
	 */
	RewindTransaction prepareRewind(RewindRequest request);

	/**
	 * After a rewind of this chain was committed: the whole-world session the world landed on, its mark the landing.
	 * It is the caller's from then on, to rewind to again and to close. Call it in the safe point of the rewind: a
	 * landing nobody took is closed at the end of the next tick. Null if there is none.
	 */
	@Nullable
	WholeWorldSession takeLanding();
}
