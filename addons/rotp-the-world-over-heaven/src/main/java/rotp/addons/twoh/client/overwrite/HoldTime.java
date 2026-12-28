package rotp.addons.twoh.client.overwrite;

/**
 * The seconds a maintained cast is set to run (GO P4): 0 until it is stopped, else a whole number of seconds; and the
 * whole seconds a running one has left. Free of the game's classes, so the source contract runs it.
 */
public final class HoldTime {
    /** Nine digits at most: whatever the box takes stays an int. */
    public static final int MAX_DIGITS = 9;

    private HoldTime() {}

    /** Whether the box takes the text: digits only, nine at most. */
    public static boolean digits(String text) {
        return text.length() <= MAX_DIGITS && text.chars().allMatch(c -> c >= '0' && c <= '9');
    }

    /** The seconds a typed text sets; empty is until stopped. */
    public static int parse(String text) {
        String t = text.strip();
        return t.isEmpty() || !digits(t) ? 0 : Integer.parseInt(t);
    }

    /** The seconds held to the longest that can be set, -1 for no such end; 0 stays without a set time. */
    public static int within(int seconds, int longest) {
        return longest < 0 ? seconds : Math.min(seconds, longest);
    }

    /** The box's text for a setting: empty until stopped, so that the box shows its hint. */
    public static String text(int seconds) {
        return seconds > 0 ? Integer.toString(seconds) : "";
    }

    /** Whole seconds from a row's ticks left, rounded up; -1 when no time was set. */
    public static long secondsLeft(long ticksLeft) {
        return ticksLeft < 0 ? -1 : Math.ceilDiv(ticksLeft, 20L);
    }
}
