package rotp.core.client;

import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.world.level.ChunkPos;

public final class ClientTimeStopClockSmokeTest {
	private ClientTimeStopClockSmokeTest() {}

	public static void run() {
		ChunkPos center = new ChunkPos(0, 0);
		TimeStopState.Instance stop = new TimeStopState.Instance(1, 3, 3, center, 1, 1, "the_world_time_stop");
		try {
			TimeStopState.putClientInstance(stop);
			ClientTimeStopHandler.tickClock(false, center);
			ClientTimeStopHandler.tickClock(true, center);
			ClientTimeStopHandler.tickClock(true, center);
			checkClock(center, 1, 2);
			ClientTimeStopHandler.tickClock(false, center);
			checkClock(center, 2, 1);
		}
		finally {
			TimeStopState.removeClientInstance(stop.id());
			ClientTimeStopHandler.reset();
		}
	}

	private static void checkClock(ChunkPos center, int elapsed, int left) {
		TimeStopState.Instance shown = TimeStopState.getClientDisplayInstance(center).orElseThrow();
		if (shown.ticksLeft() != left || shown.ticksPassed() != elapsed
				|| ClientTimeStopHandler.getTimeStopTicks() != elapsed
				|| ClientTimeStopHandler.getTimeStopLength() != elapsed + left) {
			throw new AssertionError("The time stop and its display must advance only on unpaused ticks");
		}
	}
}
