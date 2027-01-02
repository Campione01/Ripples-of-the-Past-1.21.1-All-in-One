package rotp.addons.twoh.client.canonfx;

/**
 * Ticks counted from the first game time it is given. A client runs ahead of a server that is slower than 20 ticks a second
 * and is set back by each of its time packets: over such a step the count goes on from where it was, so that what runs by it
 * ends as it should. A game time that lies farther back is another one, and the count with it. To be asked in every tick. Not
 * client-only, so that the game-test server can check it.
 */
public final class TickCount {
    /** A packet comes every 20 ticks of the server: so far ahead is the client of one at a third of its pace. */
    public static final long SET_BACK_TICKS = 40;
    private static final long NONE = Long.MIN_VALUE;

    private long base = NONE;
    private long last;

    /** @param gameTime the level's, in ticks @return the count, in ticks, 0 at the first one */
    public long at(long gameTime) {
        if (base != NONE && gameTime < last && last - gameTime <= SET_BACK_TICKS) {
            base -= last - gameTime;
        } else if (base == NONE || gameTime < base) {
            base = gameTime;
        }
        last = gameTime;
        return gameTime - base;
    }

    public void reset() {
        base = NONE;
    }
}
