package rotp.core.api.time;

import rotp.core.subsystems.time.DailyClockState;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The day count of daily hooks (the core's time stop training decay, Hamon's breathing training day and Cheat
 * Death's refresh; an add-on's own may use it too): the day of the level's day time, except across an accelerated
 * span. While any level's time runs faster ({@link LevelTimeRates.Channel#TIME} above 1), and until it has been back at 1
 * for {@link #SPAN_GAP_TICKS}, the clock stays on the day the span began on, so the whole span counts as one day
 * change at most, whatever days it crossed: Made in Heaven's climb crosses 31, a new universe's catch-up hundreds,
 * and the short cinematic between them does not split them. A span that ends on the day it began counts as none.
 * Every level reads the Overworld's day time, so the server has one clock; a client reads the plain day.
 */
public final class DailyClock {
	public static final long DAY_LENGTH = 24000L;
	/** How long the time rate must stay at 1 before a span ends (30 s). */
	public static final int SPAN_GAP_TICKS = 600;

	private DailyClock() {}

	/** The day the level's daily hooks count. */
	public static long day(Level level) {
		if (level instanceof ServerLevel serverLevel) {
			DailyClockState state = DailyClockState.of(serverLevel.getServer());
			if (state.held()) {
				return state.heldDay();
			}
		}
		return level.getDayTime() / DAY_LENGTH;
	}

	/** Whether an accelerated span holds the clock now. */
	public static boolean isHeld(Level level) {
		return level instanceof ServerLevel serverLevel && DailyClockState.of(serverLevel.getServer()).held();
	}
}
