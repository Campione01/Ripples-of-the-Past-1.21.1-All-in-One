package rotp.addons.softandwet.client;

import java.util.Set;

import javax.annotation.Nullable;

/**
 * One Soft and Wet Stand's shooting stance over time (SoftAndWetStandPoses), from what the client sees each frame:
 * whether its user is in shooting mode, and the Stand's move (its instance and its name in the moveset). No game classes,
 * so the pure test drives it. Frames between ticks ask again and get the same answer.
 *
 * <ul>
 * <li>The switch into the mode plays its own clip into the stance; the moves only the mode allows start and end in it.
 * <li>Mode on and no move: the stance (AIM). After a move that ends elsewhere: the way back into it first (INTO).
 * <li>The switch that ends the mode would play the way into the stance: the stance holds until the mode is off.
 * <li>Mode off while the stance shows, or a stance move ending with the mode off: the way out to the idle (OFF).
 * </ul>
 */
public final class StandStanceTrack {
    public enum Clip { NONE, AIM, INTO, OFF }

    public record Shown(Clip clip, int since) {
        static final Shown NONE = new Shown(Clip.NONE, 0);
        static final Shown AIM = new Shown(Clip.AIM, 0);
    }

    /** The ways into and out of the stance last 6 ticks (shooting_mode_on, shooting_mode_off). */
    public static final int EASE_TICKS = 6;
    public static final String SWITCH = "shooting_mode";
    /** Moves whose clips end in the stance. */
    public static final Set<String> ENDS_IN_STANCE =
            Set.of(SWITCH, "explosive_bubble", "rapid_fire", "charged_bomb", "item_bubble", "go_beyond");
    private static final int LONG_AGO = -1_000_000;

    private boolean wasOn;
    /** The switch that turned the mode on: its own clip carries the Stand into the stance. */
    @Nullable private Object switchingOn;
    @Nullable private Object lastAction;
    /** The last move's clip ends in the stance. */
    private boolean lastInStance;
    private int intoStart = LONG_AGO;
    private int offStart = LONG_AGO;

    public Shown next(boolean on, @Nullable Object action, @Nullable String move, int tick) {
        if (on && !wasOn) {
            switchingOn = action;
            offStart = LONG_AGO;
        }
        if (!on && wasOn && (action == null || lastInStance)) {
            // the stance was showing, held or at the end of a move ending in it
            offStart = tick;
        }
        wasOn = on;
        if (action != null) {
            if (action != lastAction) {
                lastAction = action;
                lastInStance = move != null && ENDS_IN_STANCE.contains(move);
                intoStart = LONG_AGO;
            }
            if (SWITCH.equals(move) && action != switchingOn) {
                if (on) {
                    return Shown.AIM;
                }
                if (tick - offStart < EASE_TICKS) {
                    return new Shown(Clip.OFF, tick - offStart);
                }
            }
            return Shown.NONE;
        }
        if (lastAction != null) {
            // a move has just ended
            if (on && !lastInStance) {
                intoStart = tick;
            } else if (!on && lastInStance && tick - offStart >= EASE_TICKS) {
                offStart = tick;
            }
            lastAction = null;
            lastInStance = false;
        }
        if (on) {
            return tick - intoStart < EASE_TICKS ? new Shown(Clip.INTO, tick - intoStart) : Shown.AIM;
        }
        return tick - offStart < EASE_TICKS ? new Shown(Clip.OFF, tick - offStart) : Shown.NONE;
    }
}
