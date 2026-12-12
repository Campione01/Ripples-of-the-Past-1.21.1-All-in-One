package rotp.addons.thefool.client;

/**
 * Where the sand HUD's lines go (no client classes, so a GameTest can run it). The block sits at the bottom left, under
 * the chat, whose newest line ends 40 above the bottom, and left of the off-hand slot beside the hotbar: from the top,
 * the active states, the sand count, the sand bar, the sand within reach.
 */
public record SandHudLayout(int x, int width, int statusY, int sandY, int barTop, int sourcesY) {
    public static final int LEFT = 4;
    /** Vanilla's chat: its lines end this far above the bottom of the screen. */
    public static final int CHAT_BOTTOM = 40;
    /** Half the hotbar, the off-hand slot beside it and a gap. */
    public static final int HOTBAR_HALF = 91;
    public static final int OFFHAND = 29;
    public static final int GAP = 4;
    public static final int LINE_HEIGHT = 9;
    public static final int BAR_HEIGHT = 5;
    public static final int BAR_WIDTH = 90;

    public static SandHudLayout of(int guiWidth, int guiHeight) {
        int right = guiWidth / 2 - HOTBAR_HALF - OFFHAND - GAP;
        int width = Math.max(0, right - LEFT);
        int sourcesY = guiHeight - LINE_HEIGHT - 1;
        int barTop = sourcesY - 2 - BAR_HEIGHT;
        int sandY = barTop - 2 - LINE_HEIGHT + 1;
        int statusY = sandY - LINE_HEIGHT - 1;
        return new SandHudLayout(LEFT, width, statusY, sandY, barTop, sourcesY);
    }

    public int top() {
        return statusY;
    }

    public int bottom() {
        return sourcesY + LINE_HEIGHT;
    }

    public int barWidth() {
        return Math.min(BAR_WIDTH, width);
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
