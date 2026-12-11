package rotp.addons.madeinheaven.state;

/**
 * Whether the end of a climb resets the universe (owner, rounds 2 and 5): no cooldown anywhere, only the maximum
 * number of resets, one by default in multiplayer and no limit in single player. Plain arithmetic, so the contract
 * runs it.
 */
public final class UniverseGateRules {
    public static final int UNLIMITED = -1;
    public static final int DEFAULT_MAX_RESETS_MULTIPLAYER = 1;
    public static final int DEFAULT_MAX_RESETS_SINGLEPLAYER = UNLIMITED;

    public enum Outcome {
        /** The cinematic, the cut and the new universe. */
        RESET,
        /** The cinematic only, with the limit message; nothing in the world changes. */
        LIMIT_REACHED
    }

    private UniverseGateRules() {}

    /** A dedicated server, or an integrated server opened to LAN (DECISIONS round 3). */
    public static boolean isMultiplayer(boolean dedicatedServer, boolean publishedToLan) {
        return dedicatedServer || publishedToLan;
    }

    /** The maximum that applies: below 0 there is none, 0 forbids every reset. */
    public static int maxResets(boolean multiplayer, int maxMultiplayer, int maxSingleplayer) {
        return multiplayer ? maxMultiplayer : maxSingleplayer;
    }

    public static Outcome decide(int resetsDone, boolean multiplayer, int maxMultiplayer, int maxSingleplayer) {
        int max = maxResets(multiplayer, maxMultiplayer, maxSingleplayer);
        return max < 0 || resetsDone < max ? Outcome.RESET : Outcome.LIMIT_REACHED;
    }
}
