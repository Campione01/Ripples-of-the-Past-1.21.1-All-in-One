package rotp.addons.ger.state;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.ger.state.GerRtzPresentations.PendingEndSound;
import rotp.addons.ger.state.GerRtzPresentations.Presentation;
import rotp.addons.ger.state.GerRtzTimeStopPolicy.GenerationTracker;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

/**
 * What Return to Zero keeps of one server. The sessions of its marks hold on to the server: when it stops, {@link #forget}
 * lets go of all of it.
 */
final class GerRtzHistory {
    private static final Map<MinecraftServer, GerRtzHistory> HISTORIES = new WeakHashMap<>();

    /** By user: one of each at a time. */
    final Map<UUID, GerRtzMark> marks = new HashMap<>();
    final Map<ResourceKey<Level>, GenerationTracker<TimeStopState.Instance>> activeTimeStops = new HashMap<>();
    final Map<UUID, Presentation> presentations = new HashMap<>();
    final Map<UUID, PendingEndSound> pendingEndSounds = new HashMap<>();

    private GerRtzHistory() {}

    // isStopped turns true after the server's last tick and its ServerStoppingEvent, before stopServer saves the
    // levels and logs the players out (playerLoggedOut lands here). A stopped server gets a history that is not kept.
    static GerRtzHistory of(MinecraftServer server) {
        synchronized (HISTORIES) {
            if (server.isStopped()) {
                HISTORIES.remove(server);
                return new GerRtzHistory();
            }
            return HISTORIES.computeIfAbsent(server, ignored -> new GerRtzHistory());
        }
    }

    /** The server's history; null as long as nobody there has used Return to Zero. */
    @Nullable
    static GerRtzHistory existing(MinecraftServer server) {
        synchronized (HISTORIES) {
            return HISTORIES.get(server);
        }
    }

    static void forget(MinecraftServer server) {
        GerRtzHistory removed;
        synchronized (HISTORIES) {
            removed = HISTORIES.remove(server);
        }
        if (removed != null) {
            removed.marks.values().forEach(mark -> mark.session().close());
            removed.marks.clear();
        }
    }
}
