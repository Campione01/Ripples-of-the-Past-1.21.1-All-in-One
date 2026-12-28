package rotp.addons.mandom.client.rewind;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.network.RewindTracePayload;
import rotp.addons.mandom.presentation.RewindTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The client side of the rewind presentation, started by {@link RewindTracePayload}. The server has already
 * snapped the world back when it arrives: nothing here waits for anything or holds the player.
 *
 * <p>Time is counted in client ticks of an unpaused level plus the frame's partial tick (a double, so it stays
 * exact over any session), so every part pauses with the game.
 */
public final class MandomRewindClient {
    /** The watch crown: vanilla lever click, pitched up to a small dry click. */
    static final float CROWN_PITCH = 1.8F;
    static final float CROWN_VOLUME = 0.5F;

    private static long ticks;
    private static float lastPartial;
    private static ClientLevel level;
    private static double watchStart = Double.NaN;
    private static int watchRoute;
    private static double landedAt = Double.NaN;
    private static MandomRewindVoidSound voidSound;

    private MandomRewindClient() {}

    public static void accept(RewindTracePayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel current = minecraft.level;
        if (player == null || current == null) {
            return;
        }
        if (current != level) {
            resetLevel(current);
        }
        double now = now();
        boolean self = payload.entityId() == player.getId();
        MandomRewindEchoes.claim(current, payload, now, self);
        if (!self) {
            return;
        }
        watchStart = now;
        watchRoute = payload.route();
        landedAt = Double.NaN;
        playOwnSounds(minecraft);
        if (!MandomRetraceCamera.start(minecraft, player, payload, now)) {
            landed(now);
        }
    }

    private static void playOwnSounds(Minecraft minecraft) {
        minecraft.getSoundManager().play(new SimpleSoundInstance(
                SoundEvents.LEVER_CLICK.getLocation(), SoundSource.PLAYERS, CROWN_VOLUME, CROWN_PITCH,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE,
                0.0D, 0.0D, 0.0D, true));
        stopVoid();
        voidSound = new MandomRewindVoidSound(MandomAddon.VOID.get(), RewindTimeline.VOID_VOLUME);
        minecraft.getSoundManager().play(voidSound);
    }

    private static void stopVoid() {
        if (voidSound != null) {
            voidSound.end();
            voidSound = null;
        }
    }

    /** The user's view is back with him: his afterimages and pulse play, the void fades. */
    static void landed(double now) {
        if (Double.isNaN(landedAt)) {
            landedAt = now;
            MandomRewindEchoes.startLocal(now);
        }
    }

    static double time(float partialTick) {
        return ticks + (double) partialTick;
    }

    static double now() {
        return ticks + (double) lastPartial;
    }

    static void frame(float partialTick) {
        lastPartial = partialTick;
    }

    /** Ticks since the watch appeared, or negative when none shows. */
    static float watchAge(float partialTick) {
        return Double.isNaN(watchStart) ? -1.0F : (float) (time(partialTick) - watchStart);
    }

    static int watchRoute() {
        return watchRoute;
    }

    static float voidVolume(MandomRewindVoidSound sound) {
        if (sound != voidSound) {
            return 0.0F;
        }
        return RewindTimeline.voidVolume(Double.isNaN(landedAt) ? -1.0F : (float) (now() - landedAt));
    }

    static void tick(Minecraft minecraft) {
        if (minecraft.level != level) {
            resetLevel(minecraft.level);
        }
        if (minecraft.level == null || minecraft.isPaused()) {
            return;
        }
        ticks++;
        double now = ticks;
        MandomRetraceCamera.record(minecraft);
        MandomRetraceCamera.tick(minecraft, now);
        MandomRewindEchoes.tick(now);
        if (!Double.isNaN(watchStart) && now - watchStart > RewindTimeline.WATCH_TICKS) {
            watchStart = Double.NaN;
        }
    }

    private static void resetLevel(ClientLevel current) {
        MandomRetraceCamera.reset();
        MandomRewindEchoes.reset();
        stopVoid();
        watchStart = Double.NaN;
        landedAt = Double.NaN;
        level = current;
    }

    /** Leaving the server: nothing of it is kept. */
    static void reset() {
        resetLevel(null);
    }
}
