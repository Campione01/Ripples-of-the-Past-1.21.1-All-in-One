package rotp.core.client.timeflow;

import org.jetbrains.annotations.ApiStatus;

/**
 * The regional factor the client timer runs at, as the timer hook last resolved it for the local player. Whatever the
 * client ticks, particles included, is already that much slower than real time.
 */
@ApiStatus.Internal
public final class ClientTimerRegionalFactor {
	// Written on the render thread once a frame, read by particle ticks that may run on other threads.
	private static volatile float current = 1.0F;

	public static float current() {
		return current;
	}

	public static void set(float factor) {
		current = factor;
	}

	private ClientTimerRegionalFactor() {}
}
