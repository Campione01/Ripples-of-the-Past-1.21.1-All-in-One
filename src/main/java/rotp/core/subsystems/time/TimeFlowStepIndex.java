package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

/**
 * The server's step index of each client tick of a level. The server steps an entity at the game time the Overworld's
 * tick has just moved on to, and sends each level its time just before it ticks that level: the Overworld hears one
 * less than the index of the steps that follow, every other level the index itself ({@link #sentTime}). A client ticks
 * its entities before it moves its own count of that time on. That count cannot be followed tick by tick. The two
 * clocks tick within a tick of each other, now one first and now the other, so the time the server sends sets it a
 * tick back or on every second or so; and a time that arrives in a frame that catches up with several ticks already
 * covers them, yet the frame counts them on top of it until the server sends the time again. So the index goes on by
 * one a tick. It takes the level's time when that was set by two ticks or more in a frame that runs a single tick,
 * when the two have been that far apart for two of the server's sends, or when they are further apart than a frame
 * can explain; and in a level the client has just come to, where the time it arrived with is not to be trusted, when
 * it was set by one tick too. Plain arithmetic: it loads no game class.
 */
@ApiStatus.Internal
public final class TimeFlowStepIndex {
	// A frame runs ten ticks at most; a wider gap is another time altogether.
	private static final int WIDEST_DRIFT = 20;
	// Two of the times the server sends, a second apart: a count that ran ahead in a frame is put right by the first.
	private static final int SETTLED_TICKS = 40;

	// The ticks a client is new to a level for: two of the server's sends. The time it arrived with was sent before
	// the level loaded, and to a level other than the Overworld it is sent a tick short on arrival.
	private static final int NEW_TICKS = 40;

	private boolean known;
	private long index;
	private long levelTime;
	private int apartFor;
	private int age;

	/**
	 * The time the server sent a level, as the level has counted it on to {@code levelTime}: its own count in the
	 * Overworld, one less in any other level, whose time is sent after the Overworld's tick has moved it on.
	 */
	public static long sentTime(long levelTime, boolean overworld) {
		return overworld ? levelTime : levelTime - 1;
	}

	/**
	 * The step index of the client tick that begins. {@code levelTime} is the {@link #sentTime} of the level's game
	 * time before this tick moves it on, {@code frameTicks} the ticks this frame runs and {@code lostTicks} the ones it
	 * gave up running, counted with its first tick.
	 */
	public long next(long levelTime, int frameTicks, int lostTicks) {
		long byLevel = levelTime + 1;
		long byCount = index + 1 + Math.max(0, lostTicks);
		long apart = Math.abs(byLevel - byCount);
		// The level's time did not come from the tick before: the server sent it.
		boolean set = known && levelTime != this.levelTime + 1;
		this.levelTime = levelTime;
		boolean calm = frameTicks <= 1;
		boolean take;
		if (!known || apart > WIDEST_DRIFT) {
			take = true;
		}
		else if (apart <= 1) {
			// The tick the two clocks set each other back and on by; in a level just come to, the server's word.
			take = apart == 1 && set && calm && age < NEW_TICKS;
			apartFor = 0;
		}
		else {
			take = calm && (set || ++apartFor >= SETTLED_TICKS);
		}
		if (take) {
			apartFor = 0;
		}
		age = known ? Math.min(age + 1, NEW_TICKS) : 0;
		index = take ? byLevel : byCount;
		known = true;
		return index;
	}

	/** The step index of the tick after the last one counted; of the level's time, as for {@link #next}, when none was. */
	public long upcoming(long levelTime) {
		return known ? index + 1 : levelTime + 1;
	}

	/** Another level, or none: the next tick takes its level's time. */
	public void forget() {
		known = false;
	}
}
