package rotp.addons.softandwet.client;

/**
 * Where Soft and Wet's HUD goes, free of client classes for SoftAndWetPureTest. Explosive Spin's meter stands right of
 * the crosshair on its middle line, with its mark at the outer end: clear of the core's windup (on the crosshair) and of
 * vanilla's attack indicator (under it). The plundered tiles' default row is vanilla's first effect row; the core's
 * top-right stack moves it under the effect rows that show.
 */
public final class SwHudPlacement {
    public static final int CROSSHAIR = 15;
    public static final int GAP = 4;
    public static final int BAR_HEIGHT = 5;
    public static final int MARK_GAP = 2;
    /** The spin meter's star mark, 5 by 5. */
    public static final int STAR = 5;
    /** Vanilla's effect tiles: 24 pixels, one pixel apart, from the right edge less one; 15 lower in a demo. */
    public static final int TILE = 24;
    public static final int EFFECT_TOP = 1;
    public static final int DEMO_OFFSET = 15;

    private SwHudPlacement() {}

    private static int crosshairLeft(int guiWidth) {
        return (guiWidth - CROSSHAIR) / 2;
    }

    public static int barTop(int guiHeight) {
        return (guiHeight - CROSSHAIR) / 2 + (CROSSHAIR - BAR_HEIGHT) / 2;
    }

    public static int spinLeft(int guiWidth) {
        return crosshairLeft(guiWidth) + CROSSHAIR + GAP;
    }

    public static int spinMarkLeft(int guiWidth, int length) {
        return spinLeft(guiWidth) + length + MARK_GAP;
    }

    public static int tilesTop(boolean demo) {
        return EFFECT_TOP + (demo ? DEMO_OFFSET : 0);
    }

    /** The left edge of a row of {@code count} plundered tiles laid leftward from the right edge. */
    public static int tilesLeft(int guiWidth, int count) {
        return guiWidth - 1 - TILE - (Math.max(1, count) - 1) * (TILE + 1);
    }
}
