package rotp.addons.twoh.client.overwrite;

/**
 * The holder's mark toggle (server brief 19.4, frontend brief 17.5) as the server last sent it: every touch_marks
 * carries it, the login and dimension resets included. While it is off the soul row shows the marks-off sign (hovered:
 * what it means) and the mark_toggle ability its off icon. Marks already on the list stay drawn either way.
 */
public final class MarkToggle {
    private static volatile boolean enabled = true;

    private MarkToggle() {}

    /** From the payload adapter, on the main thread. */
    public static void received(boolean now) {
        enabled = now;
    }

    /** Whether the holder's hits mark; true until the server says otherwise. */
    public static boolean enabled() {
        return enabled;
    }

    /** The soul row's sign: only once the server has said that marking is off (until then it counts as on). */
    public static boolean signShown() {
        return !enabled;
    }

    public static void reset() {
        enabled = true;
    }
}
