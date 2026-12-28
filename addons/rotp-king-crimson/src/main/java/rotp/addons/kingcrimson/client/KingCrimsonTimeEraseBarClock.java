package rotp.addons.kingcrimson.client;

import java.util.Objects;

import javax.annotation.Nullable;

/**
 * What the eraser's Time Erase bar shows, kept from frame to frame: the ticks left and the longest left seen in this
 * erase, which the bar is measured against. It holds no client types, so a GameTest drives it.
 */
public final class KingCrimsonTimeEraseBarClock {
    @Nullable
    private Object session;
    private int total;
    private int remaining;

    /** Null while nothing is shown. {@code sessionKey} names one erase; a new key starts a full bar. */
    @Nullable
    public Reading read(boolean erasing, boolean paused, Object sessionKey, long expiresAt, long gameTime) {
        if (!erasing) {
            reset();
            return null;
        }
        boolean same = Objects.equals(session, sessionKey);
        // In another's time stop the server moves the erase's end every tick but sends it only when the stop is over.
        int now = paused && same
                ? remaining
                : (int) Math.max(0L, Math.min(expiresAt - gameTime, Integer.MAX_VALUE));
        if (now <= 0) {
            reset();
            return null;
        }
        if (!same) {
            session = sessionKey;
            total = now;
        } else {
            total = Math.max(total, now);
        }
        remaining = now;
        return new Reading(remaining, total);
    }

    public void reset() {
        session = null;
        total = 0;
        remaining = 0;
    }

    public record Reading(int remainingTicks, int totalTicks) {
        public int seconds() {
            return (remainingTicks + 19) / 20;
        }

        public int filledWidth(int barWidth) {
            return (int) (barWidth * Math.min(1.0F, (float) remainingTicks / totalTicks));
        }
    }
}
