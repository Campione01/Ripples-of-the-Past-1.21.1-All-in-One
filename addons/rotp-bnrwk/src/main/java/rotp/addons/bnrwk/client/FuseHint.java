package rotp.addons.bnrwk.client;

import javax.annotation.Nullable;

/**
 * The action-bar line a player with a clock pin on him sees: how to stop its fuse (both hands empty, Use held), then
 * that he holds it. Shown again on each change and before the action bar fades.
 */
public final class FuseHint {
    public enum State { NONE, ATTACHED, HELD }

    public static final String ATTACHED_KEY = "hud.rotp_bnrwk.fuse_hint";
    public static final String HELD_KEY = "hud.rotp_bnrwk.fuse_held";
    /** Under the 60 ticks vanilla keeps an action-bar line. */
    public static final int REPEAT_TICKS = 40;

    private FuseHint() {}

    public static State state(boolean attached, boolean held) {
        return !attached ? State.NONE : held ? State.HELD : State.ATTACHED;
    }

    @Nullable
    public static String key(State state) {
        return switch (state) {
            case NONE -> null;
            case ATTACHED -> ATTACHED_KEY;
            case HELD -> HELD_KEY;
        };
    }

    public static boolean show(State before, State now, int ticksSinceShown) {
        return now != State.NONE && (now != before || ticksSinceShown >= REPEAT_TICKS);
    }
}
