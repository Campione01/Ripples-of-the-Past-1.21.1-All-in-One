package rotp.addons.thefool.client;

/**
 * Where the sand HUD's lines go, from the scaled screen height alone (no client classes, so a GameTest can run it).
 * The block hangs from the top of the vanilla hotbar: the hotbar, the experience bar, and the health, armor and food
 * rows with room for one more row stand below it, then a fixed gap.
 */
public record SandHudLayout(int x, int sandY, int barTop, int sourcesY, int glideY, int armorY) {
    public static final int LEFT = 8;
    public static final int HOTBAR_HEIGHT = 22;
    /** From the top of the hotbar to the top of the highest status row (armor, plus one extra health row). */
    public static final int STATUS_ROWS_HEIGHT = 37;
    public static final int GAP = 4;
    public static final int LINE_HEIGHT = 9;
    /** From the sand line's top to the bottom of the sources line. */
    public static final int BLOCK_HEIGHT = 19 + LINE_HEIGHT;

    public static SandHudLayout of(int guiHeight) {
        int hotbarTop = guiHeight - HOTBAR_HEIGHT;
        int bottom = hotbarTop - STATUS_ROWS_HEIGHT - GAP;
        int y = bottom - BLOCK_HEIGHT;
        return new SandHudLayout(LEFT, y, y + 11, y + 19, y - 10, y - 20);
    }

    public int top() {
        return armorY;
    }

    public int bottom() {
        return sourcesY + LINE_HEIGHT;
    }
}
