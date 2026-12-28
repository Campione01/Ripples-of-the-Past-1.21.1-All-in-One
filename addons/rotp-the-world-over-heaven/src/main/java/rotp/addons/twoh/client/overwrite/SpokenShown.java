package rotp.addons.twoh.client.overwrite;

/**
 * Whether a press of the key is meant for the write he speaks: his screen shows it, or showed it until a moment ago. The
 * render thread says what is on the screen; the network thread asks as it encodes the press.
 */
public final class SpokenShown {
    /** Who presses so soon after the end had decided to before he could see it. */
    static final long REACTION_MILLIS = 250;

    private volatile boolean shown;
    private volatile long goneAtMillis = Long.MIN_VALUE / 2;

    void show(boolean onScreen, long nowMillis) {
        if (shown && !onScreen) goneAtMillis = nowMillis;
        shown = onScreen;
    }

    boolean stops(long nowMillis) {
        return shown || nowMillis - goneAtMillis < REACTION_MILLIS;
    }
}
