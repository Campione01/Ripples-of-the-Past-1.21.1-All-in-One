package rotp.addons.d4c.client;

/**
 * The Love Train user whose light wall is being emitted right now (client thread). A golden pillar records it when it
 * is made, so an add-on's hold on one user's wall (D4CLoveTrainVisualHooks) removes exactly that wall's pillars: the
 * player a pillar follows is only the nearest one and can be a bystander or another D4C user.
 */
public final class LightWallEmitter {
    public static final int NONE = -1;
    private static int current = NONE;

    private LightWallEmitter() {}

    public static int current() {
        return current;
    }

    /** Returns the previous emitter, to hand back to {@link #end} in a finally block. */
    public static int begin(int emitter) {
        int previous = current;
        current = emitter;
        return previous;
    }

    public static void end(int previous) {
        current = previous;
    }
}
