package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

/**
 * How a client draws progress that a time-flow field advances by a rate each tick, whole steps with the fraction
 * carried. Plain arithmetic: it loads no game class.
 */
@ApiStatus.Internal
public final class TimeFlowProgress {
	private TimeFlowProgress() {}

	/**
	 * Vanilla draws an item use at {@code steps - 1 + partialTick}: the tick's one step, spread over the frames that
	 * follow it. At a rate the last tick advanced the use by {@code stepRate}, to {@code steps + fraction}; the frames
	 * after it spread that advance, {@code steps + fraction - stepRate * (1 - partialTick)}. This is the partial tick
	 * that makes vanilla's formula give that value: the frame's own at rate 1 with no fraction.
	 */
	public static float usePartialTick(double fraction, float stepRate, float partialTick) {
		if (stepRate == 1.0F && fraction == 0.0) {
			return partialTick;
		}
		return (float) (1.0 + fraction - (double) stepRate * (1.0 - partialTick));
	}

	/** The use progress vanilla's first-person formula draws from the whole use ticks done and a partial tick. */
	public static double drawnUseTicks(int useTicks, float partialTick) {
		return useTicks - 1.0 + partialTick;
	}

	/**
	 * A pause vanilla counts down one tick at a time, before its step of a tick in which the field takes {@code steps}
	 * off it: one more when the field takes none, so that vanilla's step leaves it as it was. Vanilla's step always
	 * finds a tick to take, so a pause never ends in the tick it is still counted in.
	 */
	public static int pauseBeforeVanillaStep(int pause, int steps) {
		return steps <= 0 ? pause + 1 : Math.max(1, pause - (steps - 1));
	}
}
