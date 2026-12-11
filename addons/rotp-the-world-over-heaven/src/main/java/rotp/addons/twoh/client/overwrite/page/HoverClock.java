package rotp.addons.twoh.client.overwrite.page;

import java.util.Objects;

import javax.annotation.Nullable;

/**
 * The hover window's clock and place (ui-text TEXT-RULES): a line shows its window after the pointer has stayed on it
 * for {@link #DELAY_MS}; another line, or none, starts over, and a scroll, drag or click starts over too. The window
 * sits {@link #OFFSET} right of and below the pointer and turns to the left or upward where the screen ends.
 */
public final class HoverClock {
    public static final long DELAY_MS = 1500L;
    public static final int OFFSET = 8;
    public static final int PAD = 4;
    public static final int MAX_W = 160;
    public static final int ALPHA = 0xC8;

    @Nullable
    private Object key;
    private long since;

    /** This frame's line under the pointer ({@code null}: none); true once it has stayed long enough. */
    public boolean frame(@Nullable Object key, long now) {
        if (key == null) {
            this.key = null;
            return false;
        }
        if (!Objects.equals(key, this.key)) {
            this.key = key;
            since = now;
        }
        return now - since >= DELAY_MS;
    }

    /** A scroll, drag or click: the window goes and the wait starts again. */
    public void cancel(long now) {
        since = now;
    }

    public void reset() {
        key = null;
    }

    /**
     * The window's top-left corner for a {@code w} x {@code h} window: right of and below the pointer, or left of it
     * when {@code left}; turned over where it would leave the screen, and never above or left of the screen's corner.
     */
    public static int[] place(int mx, int my, int w, int h, int screenW, int screenH, boolean left) {
        int x = left ? mx - OFFSET - w : mx + OFFSET;
        if (!left && x + w > screenW) {
            x = mx - OFFSET - w;
        }
        else if (left && x < 0) {
            x = mx + OFFSET;
        }
        x = Math.max(0, Math.min(x, screenW - w));
        int y = my + OFFSET;
        if (y + h > screenH) {
            y = my - OFFSET - h;
        }
        y = Math.max(0, Math.min(y, screenH - h));
        return new int[] {x, y};
    }
}
