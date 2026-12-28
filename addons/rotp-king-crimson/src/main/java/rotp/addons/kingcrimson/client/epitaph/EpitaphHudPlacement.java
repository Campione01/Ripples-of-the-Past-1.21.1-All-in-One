package rotp.addons.kingcrimson.client.epitaph;

/**
 * Where Epitaph's HUD draws by default, clear of vanilla's: the notice at the top (the core's top-centre stack moves it
 * under the boss bars and the rows under them), the countdown under the crosshair's attack indicator, which spans 9 to
 * 25 below the screen's middle.
 */
public final class EpitaphHudPlacement {
    public static final int NOTICE_TOP = 12;
    public static final int ATTACK_INDICATOR_BOTTOM = 25;
    public static final int ICON_SIZE = 12;
    /** The countdown's text line under the screen's middle; its icon starts 2 above it. */
    public static final int COUNTDOWN_BELOW_MIDDLE = ATTACK_INDICATOR_BOTTOM + 5;

    private EpitaphHudPlacement() {}

    public static int countdownTop(int guiHeight) {
        return guiHeight / 2 + COUNTDOWN_BELOW_MIDDLE;
    }
}
