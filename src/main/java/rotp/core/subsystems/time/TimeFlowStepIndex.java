package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

/**
 * The server's step index of each client tick of a level. The server steps an entity at the game time it has just
 * moved on to, one more than the time it sent last, in every level; a client ticks its entities before it moves its own
 * count of that time on. That count cannot be followed tick by tick. The two clocks tick within a tick of each other,
 * now one first and now the other, so the time the server sends sets it a tick back or on every second or so; and a
 * time that arrives in a frame that catches up with several ticks already covers them, yet the frame counts them on
 * top of it until the server sends the time again. So the index goes on by one a tick. It takes the level's time when
 * that was set by two ticks or more in a frame that runs a single tick, when the two have been that far apart for two
 * of the server's sends, or when they are further apart than a frame can explain. Plain arithmetic: it loads no game
 * class.
 */
@ApiStatus.Internal
public final class TimeFlowStepIndex {
	// A frame runs ten ticks at most; a wider gap is another time altogether.
	private static final int WIDEST_DRIFT = 20;
	// Two of the times the server sends, a second apart: a count that ran ahead in a frame is put right by the first.
	private static final int SETTLED_TICKS = 40;

	private boolean known;
	private long index;
	private long levelTime;
	private int apartFor;

	/**
	 * The step index of the client tick that begins. {@code levelTime} is the level's game time before this tick moves
	 * it on, {@code frameTicks} the ticks this frame runs and {@code lostTicks} the ones it gave up running, counted
	 * with its first tick.
	 */
	public long next(long levelTime, int frameTicks, int lostTicks) {
		long byLevel = levelTime + 1;
		long byCount = index + 1 + Math.max(0, lostTicks);
		long apart = Math.abs(byLevel - byCount);
		// The level's time did not come from the tick before: the server sent it.
		boolean set = known && levelTime != this.levelTime + 1;
		this.levelTime = levelTime;
		boolean take;
		if (!known || apart > WIDEST_DRIFT) {
			take = true;
		}
		else if (apart <= 1) {
			take = false;
			apartFor = 0;
		}
		else {
			take = frameTicks <= 1 && (set || ++apartFor >= SETTLED_TICKS);
		}
		if (take) {
			apartFor = 0;
		}
		index = take ? byLevel : byCount;
		known = true;
		return index;
	}

	/** The step index of the tick after the last one counted; of the level's time when none was. */
	public long upcoming(long levelTime) {
		return known ? index + 1 : levelTime + 1;
	}

	/** Another level, or none: the next tick takes its level's time. */
	public void forget() {
		known = false;
	}
}
