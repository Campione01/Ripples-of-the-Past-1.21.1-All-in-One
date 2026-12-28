package rotp.addons.mandom.presentation;

/**
 * When the retracing view gives the player his own view back: at once on any attack, use or movement input, so the
 * retrace never costs control, and whenever the player can no longer be shown a past view (hurt, a screen, death,
 * another level or player). Each signal alone ends it.
 */
public final class RetraceCancelRule {
    /** Movement, jump or sneak held: the body moves while the view is elsewhere. */
    public static final int MOVE = 1;
    /** A key or mouse button newly pressed, or the wheel turned (attack and use included). */
    public static final int PRESS = 1 << 1;
    /** The player turned his view past the dead zone. */
    public static final int TURN = 1 << 2;
    public static final int HURT = 1 << 3;
    public static final int SCREEN = 1 << 4;
    public static final int DEAD = 1 << 5;
    /** Another level, another player entity, or the camera on another entity. */
    public static final int LEFT = 1 << 6;

    public static final float TURN_DEAD_ZONE_DEGREES = 3.0F;

    /** GLFW values, kept here so the rule runs without the window library. */
    public static final int ACTION_PRESS = 1;
    public static final int KEY_F1 = 290;
    public static final int KEY_F2 = 291;
    public static final int KEY_F3 = 292;
    public static final int KEY_F11 = 300;

    private RetraceCancelRule() {}

    public static boolean ends(int signals) {
        return signals != 0;
    }

    public static int movement(
            boolean up, boolean down, boolean left, boolean right, boolean jump, boolean sneak) {
        return up || down || left || right || jump || sneak ? MOVE : 0;
    }

    public static int turn(float startYaw, float startPitch, float yaw, float pitch) {
        float turned = Math.abs(RewindPath.wrapDegrees(yaw - startYaw)) + Math.abs(pitch - startPitch);
        return turned > TURN_DEAD_ZONE_DEGREES ? TURN : 0;
    }

    /** A key: only a new press counts, and not the keys that hide the HUD, take a screenshot, debug or fullscreen. */
    public static int key(int key, int action) {
        return action == ACTION_PRESS && !ignoredKey(key) ? PRESS : 0;
    }

    public static int button(int action) {
        return action == ACTION_PRESS ? PRESS : 0;
    }

    public static boolean ignoredKey(int key) {
        return key == KEY_F1 || key == KEY_F2 || key == KEY_F3 || key == KEY_F11;
    }

    /** Hurt again: the hurt timer rose since the last look (it only counts down otherwise). */
    public static int hurt(int lastHurtTime, int hurtTime) {
        return hurtTime > lastHurtTime ? HURT : 0;
    }
}
