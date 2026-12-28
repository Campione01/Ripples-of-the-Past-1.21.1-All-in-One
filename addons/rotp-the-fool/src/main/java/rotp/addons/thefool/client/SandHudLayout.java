package rotp.addons.thefool.client;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where the sand HUD's lines go (no client classes, so a GameTest can run it). The block sits at the bottom left, under
 * the chat, whose newest line ends 40 above the bottom, and left of the off-hand slot beside the hotbar: from the top,
 * the active states, the sand line (the bar's name and its number), the sand bar, the sand within reach.
 *
 * <p>Where the room beside the off-hand slot cannot hold the longest line of the sand within reach, that line stands
 * parts into two rows. The active states, the widest row, and the sand held then stand above the slot, where the room
 * goes on to the hearts; the sand nearby, the sand line and the bar stand beside it. A row still too wide for its place
 * is drawn smaller ({@link #rowScale}), never left out.
 *
 * @param width the room beside the off-hand slot
 * @param aboveWidth the room above the slot, up to the hearts
 * @param nearbyY the second row, or {@link #ONE_LINE} where one line at {@code sourcesY} holds both
 */
public record SandHudLayout(int x, int width, int aboveWidth, int statusY, int sandY, int barTop, int sourcesY, int nearbyY) {
    public static final int ONE_LINE = -1;
    /** Counts for the longest line: 37 stacks of 64 held are 2368, and a desert has thousands nearby. */
    public static final int WIDEST_COUNT = 9999;
    public static final int LEFT = 4;
    /** Vanilla's chat: its lines end this far above the bottom of the screen. */
    public static final int CHAT_BOTTOM = 40;
    /** Half the hotbar, the off-hand slot beside it and a gap. */
    public static final int HOTBAR_HALF = 91;
    public static final int OFFHAND = 29;
    public static final int GAP = 4;
    /** Vanilla's off-hand slot reaches this far up from the bottom of the screen. */
    public static final int OFFHAND_TOP = 23;
    public static final int LINE_HEIGHT = 9;
    public static final int BAR_HEIGHT = 5;
    public static final int BAR_WIDTH = 90;
    /** Between the sand line's name and its number. */
    public static final int NUMBER_GAP = 4;

    private static final Pattern COUNT = Pattern.compile("%(?:([12])\\$)?s");

    /** @param longestSources the width of the line of the sand within reach with {@link #WIDEST_COUNT} twice */
    public static SandHudLayout of(int guiWidth, int guiHeight, int longestSources) {
        int right = guiWidth / 2 - HOTBAR_HALF - OFFHAND - GAP;
        int width = Math.max(0, right - LEFT);
        int aboveWidth = Math.max(0, guiWidth / 2 - HOTBAR_HALF - GAP - LEFT);
        if (longestSources > width) {
            // 40 pixels for four lines and the bar: the line of the sand held has no descenders to touch the next
            int barTop = guiHeight - BAR_HEIGHT;
            int sandY = barTop - LINE_HEIGHT;
            int statusY = guiHeight - CHAT_BOTTOM;
            return new SandHudLayout(LEFT, width, aboveWidth, statusY, sandY, barTop, statusY + LINE_HEIGHT,
                    sandY - LINE_HEIGHT);
        }
        int sourcesY = guiHeight - LINE_HEIGHT - 1;
        int barTop = sourcesY - 2 - BAR_HEIGHT;
        int sandY = barTop - 2 - LINE_HEIGHT + 1;
        int statusY = sandY - LINE_HEIGHT - 1;
        return new SandHudLayout(LEFT, width, aboveWidth, statusY, sandY, barTop, sourcesY, ONE_LINE);
    }

    /**
     * The size a row is drawn at, 1 where it fits its room. {@code widest} is the row at its longest, so the size stays
     * while its numbers change. A font pixel keeps a whole number of screen pixels where that leaves it at least two.
     */
    public static float rowScale(int widest, int room, int guiScale) {
        if (widest <= room) {
            return 1.0F;
        }
        int steps = guiScale * room / widest;
        return steps >= 2 ? steps / (float) guiScale : room / (float) widest;
    }

    public boolean twoRows() {
        return nearbyY != ONE_LINE;
    }

    public int top() {
        return Math.min(statusY, sourcesY);
    }

    public int bottom() {
        return Math.max(barTop + BAR_HEIGHT, sourcesY + LINE_HEIGHT);
    }

    /**
     * The one line's text as two rows, parted at the mark between its two counts, or after the first count where it has
     * none; the mark itself goes. A text without two counts stays one row.
     */
    public static List<String> sourceRows(String text, int held, int nearby) {
        Matcher counts = COUNT.matcher(text);
        if (!counts.find()) {
            return List.of(text);
        }
        int firstEnd = counts.end();
        String first = counts.group(1);
        if (!counts.find()) {
            return List.of(counts.replaceFirst(String.valueOf("2".equals(first) ? nearby : held)));
        }
        int part = firstEnd;
        int rest = firstEnd;
        for (int i = firstEnd; i < counts.start(); i++) {
            if (",;/|\uff0c\uff1b\u3001\u060c".indexOf(text.charAt(i)) >= 0) {
                part = i;
                rest = i + 1;
                break;
            }
        }
        boolean swapped = "2".equals(first);
        return List.of(
                COUNT.matcher(text.substring(0, part).strip()).replaceFirst(String.valueOf(swapped ? nearby : held)),
                COUNT.matcher(text.substring(rest).strip()).replaceFirst(String.valueOf(swapped ? held : nearby)));
    }

    public int barWidth() {
        return Math.min(BAR_WIDTH, width);
    }

    /**
     * Whether the sand line names its bar: the name fits with the number's room after it, a room of 0 while the
     * player's bar numbers are off; else the line holds the number alone.
     */
    public static boolean nameFits(int width, int nameWidth, int numberRoom) {
        return nameWidth + (numberRoom > 0 ? NUMBER_GAP + numberRoom : 0) <= width;
    }

    public static int numberX(int x, int nameWidth) {
        return x + nameWidth + NUMBER_GAP;
    }

    /** Nothing in Creative; before the summon only the sand count and bar, which tell whether the summon is paid. */
    public static boolean shown(boolean owner, boolean creative) {
        return owner && !creative;
    }

    public static boolean full(boolean summoned) {
        return summoned;
    }

    /** Whole seconds left, a started second counting as one: 1 to 20 ticks show 1 s, never 0 s while it lasts. */
    public static int seconds(int ticks) {
        return ticks <= 0 ? 0 : (ticks + 19) / 20;
    }
}
