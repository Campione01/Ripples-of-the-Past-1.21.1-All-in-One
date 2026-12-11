package rotp.addons.ger.state;

import rotp.core.client.cosmos.CosmosPackRoute;

/** How Return to Zero's cosmos is drawn under what the player runs: the core's routes, for Return to Zero's marker. */
public enum GerRtzPackRoute {
    /** No shader pack: the sky renderer draws the cosmos. */
    NO_SHADERS,
    /** The pack declares the marker in its id map and draws the cosmos itself. */
    DECLARED,
    /** Any other pack: the mod paints the cosmos over the pack's final image. */
    UNDECLARED;

    /** The pack's name for the void and the id it must give it; no such entity exists, the line in entity.properties is the declaration. */
    public static final String MARKER_NAMESPACE = "geraddon";
    public static final String MARKER_PATH = "rtz_cosmic_void";
    public static final int MARKER_ID = 10098;

    public static GerRtzPackRoute of(CosmosPackRoute route) {
        return values()[route.ordinal()];
    }

    public static GerRtzPackRoute choose(boolean packInUse, int declaredId) {
        return of(CosmosPackRoute.choose(packInUse, declaredId, MARKER_ID));
    }

    /**
     * What a client logs as a Return to Zero starts on it: the look its settings chose for the trigger, and the route its cosmos
     * takes. With shaders off nothing else in the log tells which look a client showed (pass 4g, B5-PF6).
     */
    public static String startLine(boolean timeEraseTrigger, String look, GerRtzPackRoute route) {
        return "Return to Zero starts on this client: look " + look
                + (timeEraseTrigger ? " (it ended a King Crimson Time Erase)" : " (an ordinary rewind)")
                + ", route " + route;
    }
}
