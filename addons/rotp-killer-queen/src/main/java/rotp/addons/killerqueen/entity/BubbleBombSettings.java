package rotp.addons.killerqueen.entity;

import javax.annotation.Nullable;

import rotp.addons.killerqueen.KillerQueenConfig;
import rotp.addons.killerqueen.network.BubbleSettingsPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * The bubble's settings as its clients read them (KQ-BUBBLE-03). The game sends a server config to a client only when
 * he logs in, so a live edit of the file reached the clients only after they reconnected; the server sends these again
 * whenever its config reloads.
 */
public final class BubbleBombSettings {
    @Nullable
    private static volatile BubbleSettingsPayload received;

    private BubbleBombSettings() {}

    /** On a client: what the server sent last, else the config as the game synced it at login. */
    public static boolean visibleToOthers() {
        BubbleSettingsPayload settings = received;
        return settings != null ? settings.visibleToOthers() : KillerQueenConfig.bubbleVisibleToOthers();
    }

    public static double revealParticleRadius() {
        BubbleSettingsPayload settings = received;
        return settings != null ? settings.revealParticleRadius() : KillerQueenConfig.bubbleRevealParticleRadius();
    }

    public static void receive(@Nullable BubbleSettingsPayload settings) {
        received = settings;
    }

    public static BubbleSettingsPayload current() {
        return new BubbleSettingsPayload(KillerQueenConfig.bubbleVisibleToOthers(),
                KillerQueenConfig.bubbleRevealParticleRadius());
    }

    public static void sendTo(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, current());
    }

    // The config reloads on its file watcher's thread; the players are reached from the server's
    public static void onConfigReload(ModConfigEvent.Reloading event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (event.getConfig().getSpec() == KillerQueenConfig.SPEC && server != null) {
            server.execute(() -> PacketDistributor.sendToAllPlayers(current()));
        }
    }
}
