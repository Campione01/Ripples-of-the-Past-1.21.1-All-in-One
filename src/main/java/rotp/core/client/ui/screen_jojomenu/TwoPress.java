package rotp.core.client.ui.screen_jojomenu;

import javax.annotation.Nullable;

/**
 * A button that asks before it acts (Delete gene): the first press on a thing arms it, a second press on the same thing
 * within {@link #WINDOW_MILLIS} acts. No Shift-click: the controls rule keeps modifier keys out of the screens' actions.
 */
final class TwoPress {
    static final long WINDOW_MILLIS = 4000;

    @Nullable private String armed;
    private long armedAt;

    /** Whether this press on {@code id} acts (the second one); else it arms. */
    boolean press(String id, long now) {
        if (armed(id, now)) {
            armed = null;
            return true;
        }
        armed = id;
        armedAt = now;
        return false;
    }

    /** Whether the next press on {@code id} acts. */
    boolean armed(String id, long now) {
        return id.equals(armed) && now - armedAt <= WINDOW_MILLIS;
    }

    void reset() {
        armed = null;
    }
}
