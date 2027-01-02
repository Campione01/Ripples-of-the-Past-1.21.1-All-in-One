package rotp.addons.twoh.client.canonfx.wind;

import rotp.addons.twoh.client.canonfx.TickCount;

/**
 * When a whirlwind is seen: by the level's own game time and not by FxClock. The wind itself is the server's and is counted by
 * that time there, so on a server below 20 ticks a second a picture that goes on over each of its time packets would be gone
 * while the wind still strikes. Not client-only, so that the game-test server can check it.
 *
 * @param start when it began, a game time in ticks
 * @param lead  its lead-in, in ticks; 0 for a mini tornado
 * @param live  its column, in ticks
 * @param heard whether its column has been heard to rise
 */
public record WindTime(long start, int lead, int live, boolean heard) {
    /** Kept so long after its end. */
    private static final int LINGER_TICKS = 2;

    public static WindTime cast(long gameTime, int lead, int live) {
        return new WindTime(gameTime, lead, live, false);
    }

    /**
     * To be asked in every tick, before the others. A client that had run ahead of the server when the wind began may be set
     * back to before that; the wind is there all the same: it begins then, and ends when it would have.
     */
    public WindTime at(long gameTime) {
        return gameTime < start && start - gameTime <= TickCount.SET_BACK_TICKS
                ? new WindTime(gameTime, lead, live + (int) (start - gameTime), heard) : this;
    }

    /** Also where the game time lies so far back that it is another one. */
    public boolean isOver(long gameTime) {
        return gameTime < start || gameTime - start > lead + live + LINGER_TICKS;
    }

    /** Ticks since it began, {@code partial} of one more. */
    public float age(long gameTime, float partial) {
        return Math.max(0L, gameTime - start) + partial;
    }

    /** Whether its column rises and has not been heard yet, however often the time is set back; a mini tornado has no sound. */
    public boolean isToBeHeard(long gameTime) {
        return !heard && lead > 0 && gameTime - start >= lead;
    }

    public WindTime afterHeard() {
        return new WindTime(start, lead, live, true);
    }
}
