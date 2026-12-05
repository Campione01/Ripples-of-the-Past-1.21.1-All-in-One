package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

/**
 * One entity's time on a client while the server runs its whole ticks at a rate: which client ticks it takes, as the
 * server takes them, and how far the frames between two of them have got. The server steps an entity
 * {@code floor((t + 1) r) - floor(t r)} times at step index {@code t}, its game time; a client counts the same steps
 * through the same indices, so what it simulates itself stays where the server has it. Below rate 1 a step is drawn
 * over all the ticks until the next one, not within one and then held. Plain arithmetic: it loads no game class.
 */
@ApiStatus.Internal
public final class TimeFlowEntityClock {
	// EntityTimeRates.MAX_RATE, repeated here so that this class stays free of game classes
	private static final float MAX_RATE = 64.0F;
	private static final int LONGEST_WAIT = 65536;
	// A client's step index is corrected by a tick or two; a wider gap, either way, is another count altogether.
	private static final int WIDEST_CORRECTION = 2;
	// The client ticks an entity waits at most for a tracking position during a handoff
	private static final int PLACEMENT_WAIT = 2;

	private float rate;
	// The last step index whose steps were taken, and the client tick that asked for them
	private long through;
	private long askedAt;
	// In client ticks: when the frames of the last step began, and how long they take over it
	private double shownFrom;
	private double shownOver;
	// The client ticks the entity still waits for a tracking position
	private int held;
	private boolean heldStep;
	private boolean predictedStep;

	/** A clock that starts at the frame {@code partialTick} into client tick {@code tick}; see {@link #retime}. */
	public TimeFlowEntityClock(float rate, long nextIndex, long tick, float partialTick) {
		retime(rate, nextIndex, tick, partialTick);
	}

	public float rate() {
		return rate;
	}

	/** LevelTickRateState.stepsAt for one step a tick at rate 1. */
	public static int stepsAt(long index, float rate) {
		double perTick = Math.min(rate, MAX_RATE);
		return (int) (Math.floor((index + 1) * perTick) - Math.floor(index * perTick));
	}

	/**
	 * The steps the entity takes in client tick {@code tick}, of this step index: those of every index since the last
	 * one taken, so an index set forward a tick or two loses no step and one set back repeats none. An entity that
	 * was not asked in the tick before (it stood in stopped time, or rode another), or whose index is set further
	 * than that, takes up from this index: what it missed is not made up for, and it does not wait for what it
	 * had taken.
	 */
	public int steps(long index, long tick) {
		if (held > 0) {
			held--;
			heldStep |= stepsAt(index, rate) > 0;
			through = index;
			askedAt = tick;
			return 0;
		}
		if (tick - askedAt > 1 || Math.abs(index - through - 1) > WIDEST_CORRECTION) {
			through = index - 1;
		}
		askedAt = tick;
		if (index <= through) {
			return 0;
		}
		double perTick = Math.min(rate, MAX_RATE);
		int steps = (int) (Math.floor((index + 1) * perTick) - Math.floor((through + 1) * perTick));
		through = index;
		if (predictedStep && steps > 0) {
			predictedStep = false;
			steps--;
		}
		return steps;
	}

	/**
	 * A new entity takes no step until the tracker places it, or two client ticks have gone by.
	 */
	public void holdUntilPlaced() {
		holdUntilPlaced(PLACEMENT_WAIT);
	}

	void holdUntilPlaced(int ticks) {
		held = ticks;
		heldStep = false;
	}

	/** The server's tracker sent the entity's position. */
	public void placed() {
		held = 0;
	}

	/** Count an already simulated step once, including any step skipped while waiting for placement. */
	void keepPredictedStep() {
		predictedStep = !heldStep;
	}

	void forgetPredictedStep() {
		predictedStep = false;
	}

	/** The entity stepped in client tick {@code tick}, of this step index: its frames run until its next step. */
	public void stepped(long index, long tick) {
		shownFrom = tick;
		shownOver = ticksUntilStep(index + 1, rate);
	}

	/**
	 * The partial tick to draw the entity with, {@code partialTick} into the frames after client tick {@code tick}:
	 * how much of its last step those frames have covered. The frame's own while it steps every tick.
	 */
	public float partialTick(long tick, float partialTick) {
		double covered = (tick - shownFrom + partialTick) / shownOver;
		return (float) Math.max(0.0, Math.min(1.0, covered));
	}

	/**
	 * A rate from this frame on. {@code nextIndex} is the step index of the next client tick. The frames carry on from
	 * what is drawn now (the caller makes that the entity's old position) to the entity's next step at the new rate.
	 */
	public void retime(float rate, long nextIndex, long tick, float partialTick) {
		// A paused or frozen frame reports a partial tick of 1: there is still a next tick to draw up to.
		float into = Math.max(0.0F, Math.min(partialTick, 0.999F));
		this.rate = rate;
		forgetPredictedStep();
		through = nextIndex - 1;
		askedAt = tick;
		shownFrom = tick + into;
		shownOver = ticksUntilStep(nextIndex, rate) - into;
	}

	/** The client ticks from now until one steps, when the next has step index {@code index}: 1 when that one does. */
	public static int ticksUntilStep(long index, float rate) {
		if (!(rate > 0.0F)) {
			return 1;
		}
		for (int ticks = 1; ticks < LONGEST_WAIT; ticks++) {
			if (stepsAt(index + ticks - 1, rate) > 0) {
				return ticks;
			}
		}
		return LONGEST_WAIT;
	}
}
