package rotp.addons.ger.client;

import java.util.List;

import rotp.addons.ger.network.GerRtzPayloads.StartPayload;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Whether the local player is shown Requiem's cosmos in place of the stop or the erase he is in (an invasion, by the
 * server's say). It is kept as a wish and carried out each tick, so that a Return to Zero shown in the meantime, which
 * takes the presentation for its own length, does not lose it.
 */
@OnlyIn(Dist.CLIENT)
public final class GerInvasionClientState {
    // Longer than any stop or erase; the end comes from the server's word, or from the level going away.
    private static final int SUSTAINED_KEEP_TICKS = 1_000_000;
    private static boolean wanted;

    private GerInvasionClientState() {}

    public static void set(boolean on) {
        wanted = on;
    }

    public static boolean wanted() {
        return wanted;
    }

    /** The rule the core asks for the stop the local player is shown; it never replaces an absolute stop's. */
    public static boolean replacesStopBackground(TimeStopState.Instance stop) {
        return wanted;
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (minecraft.level == null || player == null) {
            reset();
            return;
        }
        if (wanted) {
            if (GerRtzClientState.active() == null || GerRtzClientState.sustainedEnding()) {
                GerRtzClientState.startSustained(new StartPayload(
                        player.getUUID(),
                        player.getId(),
                        GerRtzRewindService.VFX_EXPAND_TICKS,
                        SUSTAINED_KEEP_TICKS,
                        GerRtzRewindService.VFX_CLOSE_TICKS,
                        GerRtzRewindService.VFX_FADE_IN_TICKS,
                        GerRtzRewindService.VFX_FADE_OUT_TICKS,
                        0,
                        GerRtzRewindService.VFX_MODE_TIME_ERASE,
                        player.position(),
                        0,
                        List.of()));
            }
        }
        else if (GerRtzClientState.sustainedActive()) {
            GerRtzClientState.endSustained();
        }
    }

    public static void reset() {
        wanted = false;
        GerRtzClientState.dropSustained();
    }
}
