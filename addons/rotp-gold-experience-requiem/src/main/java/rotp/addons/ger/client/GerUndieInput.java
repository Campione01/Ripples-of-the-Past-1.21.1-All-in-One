package rotp.addons.ger.client;

/**
 * What the blank Undie screen lets through, apart from drawing so it can be checked outside the game: Escape opens the
 * pause menu, where the player can also leave the world; every other key stays held back, as on the death screen. Back
 * from the menu, the death screen the dead player is shown is the Undie screen again.
 */
public final class GerUndieInput {
    /** GLFW_KEY_ESCAPE. */
    public static final int ESCAPE = 256;

    private GerUndieInput() {}

    public static boolean opensPauseMenu(int keyCode) {
        return keyCode == ESCAPE;
    }

    /** Whether a loop death puts the Undie screen up: not over itself, and not over the pause menu the player opened. */
    public static boolean coversScreen(boolean undieOpen, boolean pauseOpen) {
        return !undieOpen && !pauseOpen;
    }
}
