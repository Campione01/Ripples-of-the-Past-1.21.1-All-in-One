package rotp.addons.twoh.client.overwrite;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * The holder's mark toggle (server brief 19.4, frontend brief 17.5) as the server last sent it: every touch_marks
 * carries it, the login and dimension resets included. While it is off the soul row shows the marks-off sign (hovered:
 * what it means) and the mark_toggle ability its off icon; a change the player made is said once on the action bar.
 * Marks already on the list stay drawn either way.
 */
public final class MarkToggle {
    static final String SAY_ON = "hud.rotp_twoh.marks.on";
    static final String SAY_OFF = "hud.rotp_twoh.marks.off";

    private static volatile boolean enabled = true;
    private static boolean known;

    private MarkToggle() {}

    /**
     * Takes the toggle a touch_marks carried and returns the action-bar key to say, or null. Only a change says
     * something: never the first value after login, never a reset (login, dimension change).
     */
    @Nullable
    static String accept(boolean now, boolean reset) {
        boolean changed = known && now != enabled;
        enabled = now;
        known = true;
        if (!changed || reset) {
            return null;
        }
        return now ? SAY_ON : SAY_OFF;
    }

    /** From the payload adapter, on the main thread. */
    public static void received(boolean now, boolean reset) {
        String line = accept(now, reset);
        if (line != null) {
            OwHud.say(Component.translatable(line), false);
        }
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
        known = false;
    }
}
