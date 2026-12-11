package rotp.addons.madeinheaven.state;

import javax.annotation.Nullable;

import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import net.minecraft.server.MinecraftServer;

/** The server's side of UniverseGateRules: what counts as multiplayer here, and the limits in force. */
public final class UniverseGate {
    // A game test server is neither dedicated nor published; its tests choose.
    @Nullable private static volatile Boolean multiplayerForTests;

    private UniverseGate() {}

    public static boolean isMultiplayer(MinecraftServer server) {
        Boolean forced = multiplayerForTests;
        if (forced != null) {
            return forced;
        }
        return UniverseGateRules.isMultiplayer(server.isDedicatedServer(), server.isPublished());
    }

    public static UniverseGateRules.Outcome decide(MinecraftServer server, UniverseSavedData data) {
        MadeInHeavenServerConfig.Universe settings = MadeInHeavenServerConfig.universe();
        return UniverseGateRules.decide(data.resetCount(), isMultiplayer(server),
                settings.maxResetsMultiplayer(), settings.maxResetsSingleplayer());
    }

    /** The limit that applies on this server, below 0 for none. */
    public static int maxResets(MinecraftServer server) {
        MadeInHeavenServerConfig.Universe settings = MadeInHeavenServerConfig.universe();
        return UniverseGateRules.maxResets(isMultiplayer(server),
                settings.maxResetsMultiplayer(), settings.maxResetsSingleplayer());
    }

    public static void forceMultiplayerForTests(@Nullable Boolean multiplayer) {
        multiplayerForTests = multiplayer;
    }
}
