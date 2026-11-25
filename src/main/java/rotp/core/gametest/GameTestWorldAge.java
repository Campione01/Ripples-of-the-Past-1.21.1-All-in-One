package rotp.core.gametest;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * For a test that makes something of the past, such as a Gold Experience lifeform made 7 minutes ago: a game time from
 * before the world's first tick reads as unknown, and a game test world starts young. Such a test lets the world run
 * that long first, from the test's body; its timeout holds the wait and {@link #SPARE_TICKS} more.
 */
final class GameTestWorldAge {
	static final int SPARE_TICKS = 100;

	private GameTestWorldAge() {}

	/** Runs the body on the next tick in a world older than {@code ticks}, else on the tick the world is that old. */
	static void whenOlderThan(GameTestHelper helper, long ticks, Runnable body) {
		helper.runAfterDelay(Math.max(1L, ticks - helper.getLevel().getGameTime()), body);
	}
}
