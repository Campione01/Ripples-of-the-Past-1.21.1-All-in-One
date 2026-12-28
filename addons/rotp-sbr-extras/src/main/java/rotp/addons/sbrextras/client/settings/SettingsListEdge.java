package rotp.addons.sbrextras.client.settings;

/**
 * The world settings list's edges: a row half past one is drawn clipped there, its number box with it, and only the
 * part inside the list takes the mouse. No client classes, so the contract can call it.
 */
public final class SettingsListEdge {
    private SettingsListEdge() {}

    /** Whether any of a row {@code height} high at {@code y} is inside the list, {@code top} to {@code bottom}. */
    public static boolean shows(int y, int height, int top, int bottom) {
        return y + height > top && y < bottom;
    }

    /** Whether the mouse is inside the list's height. */
    public static boolean inside(double mouseY, int top, int bottom) {
        return mouseY >= top && mouseY < bottom;
    }
}
