package rotp.addons.ger.client;

import java.util.UUID;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import rotp.addons.ger.network.GerRtzPayloads.RunningPayload;
import rotp.addons.ger.network.GerRtzPayloads.StartPayload;
import rotp.addons.ger.state.GerRtzPackRoute;
import rotp.core.client.ClientGlobals;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

public final class GerRtzClientState {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static StartPayload active;
    private static ClientLevel activeLevel;
    private static Mode effectiveMode = Mode.OFF;
    private static int elapsedTicks;
    // An invasion's cosmos: it has no end of its own, so it runs on a very long keep and fades when it is ended.
    private static boolean sustained;

    private GerRtzClientState() {}

    public static void syncRunning(
            Player player, RunningPayload payload) {
        if (player != null && player.getUUID().equals(payload.owner())) {
            GoldExperienceRequiemAddon.playerState(player)
                    .setReturnToZero(payload.setAt(), payload.center(), payload.level());
        }
    }

    public static void start(StartPayload payload) {
        clearActive();
        active = payload;
        activeLevel = Minecraft.getInstance().level;
        boolean timeEraseTrigger = payload.mode() == 1;
        effectiveMode = GerRtzVfxSettings.modeFor(
                timeEraseTrigger);
        LOGGER.info(GerRtzPackRoute.startLine(
                timeEraseTrigger,
                effectiveMode.id(),
                GerRtzPackAccess.route()));
        elapsedTicks = Math.min(
                payload.elapsedTicks(),
                presentationTotalTicks(payload));
        GerRtzDiagnostics.begin(payload, effectiveMode);
        updateDiagnostics(0.0F);
        // It plays once: whoever comes in later does not hear it from its beginning.
        if (elapsedTicks == 0 && hearsRequiem()) {
            GerRtzDiagnostics.recordLoopSoundPlayRequest();
            Minecraft.getInstance()
                    .getSoundManager()
                    .play(new GerReturnToZeroSound(payload));
        }
        setLocalPresentationFlag(payload.owner(), true);
    }

    // 1.16 PlayReturnToZeroSoundS2CPacket: a sound of the Stand, for those who can hear it.
    private static boolean hearsRequiem() {
        return sourceEntity() instanceof StandEntity stand
                ? ClientGlobals.canHearStand(stand)
                : ClientGlobals.canHearStands;
    }

    /**
     * The cosmos of an invasion, for the local player: the time-erase look with no Return to Zero behind it, so no loop
     * sound and no presentation flag, and none of the ghost trails.
     */
    public static void startSustained(StartPayload payload) {
        clearActive();
        active = payload;
        activeLevel = Minecraft.getInstance().level;
        sustained = true;
        effectiveMode = GerRtzVfxSettings.modeFor(true);
        elapsedTicks = 0;
        LOGGER.info("Requiem's cosmos of an invasion starts on this client: look {}, route {}",
                effectiveMode.id(),
                GerRtzPackAccess.route());
        GerRtzDiagnostics.begin(payload, effectiveMode);
        updateDiagnostics(0.0F);
    }

    public static boolean sustainedActive() {
        return active != null && sustained;
    }

    /** The cosmos of an invasion that has been told to end and is fading. */
    public static boolean sustainedEnding() {
        return sustainedActive() && elapsedTicks >= fadeOutStart(active);
    }

    /** Lets the cosmos of an invasion fade out from where it stands. */
    public static void endSustained() {
        if (sustainedActive()) {
            elapsedTicks = Math.max(elapsedTicks, fadeOutStart(active));
        }
    }

    public static void dropSustained() {
        if (sustained) {
            clearActive();
        }
    }

    public static void stop(UUID owner) {
        if (active != null && active.owner().equals(owner)) {
            clearActive();
        }
        setLocalPresentationFlag(owner, false);
    }

    public static void tick() {
        if (active == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null
                || minecraft.level != activeLevel) {
            reset();
            return;
        }
        Player owner = minecraft.level.getPlayerByUUID(
                active.owner());
        Entity source = sourceEntity();
        updateDiagnostics(0.0F);
        if (owner == null
                || !owner.isAlive()
                || source == null
                || !source.isAlive()) {
            reset();
            return;
        }
        elapsedTicks++;
        updateDiagnostics(0.0F);
        if (elapsedTicks >= presentationTotalTicks(active)) {
            stop(active.owner());
        }
    }

    public static StartPayload active() {
        return active;
    }

    public static int elapsedTicks() {
        return elapsedTicks;
    }

    public static Mode activeMode() {
        return active != null ? effectiveMode : Mode.OFF;
    }

    /** The time-erase look of a Return to Zero takes the terrain away; the cosmos of an invasion, where he plays, does not. */
    public static boolean hidesTerrain() {
        return active != null && !sustained && effectiveMode == Mode.TIME_ERASE;
    }

    public static float lifecycleAlpha(float partialTick) {
        if (active == null) {
            return 0.0F;
        }
        float elapsed = elapsedTicks + partialTick;
        float alpha = active.fadeInTicks() > 0
                ? Mth.clamp(
                        elapsed / active.fadeInTicks(),
                        0.0F,
                        1.0F)
                : 1.0F;
        float remaining =
                presentationTotalTicks(active) - elapsed;
        float fadeOutStart =
                active.expandTicks() + active.keepTicks();
        if (active.fadeOutTicks() > 0) {
            alpha = Math.min(
                    alpha,
                    Mth.clamp(
                            elapsed >= fadeOutStart
                                    ? remaining
                                            / active.fadeOutTicks()
                                    : 1.0F,
                            0.0F,
                            1.0F));
        }
        return alpha;
    }

    static float normalStormAlpha(float partialTick) {
        if (active == null || activeMode() != Mode.NORMAL) {
            return 0.0F;
        }
        float remaining = presentationTotalTicks(active)
                - (elapsedTicks + partialTick);
        return Mth.clamp(remaining / 5.0F, 0.0F, 1.0F);
    }

    static int presentationTotalTicks(
            StartPayload payload) {
        long ticks = (long) payload.expandTicks()
                + payload.keepTicks()
                + Math.max(
                        payload.closeTicks(),
                        payload.fadeOutTicks());
        return (int) Math.min(
                Integer.MAX_VALUE,
                Math.max(1L, ticks));
    }

    private static int fadeOutStart(StartPayload payload) {
        return payload.expandTicks() + payload.keepTicks();
    }

    public static boolean isCurrent(StartPayload trigger) {
        return active == trigger;
    }

    public static void reset() {
        clearActive();
    }

    private static void setLocalPresentationFlag(
            UUID owner, boolean active) {
        Player player = Minecraft.getInstance().player;
        if (player != null
                && player.getUUID().equals(owner)) {
            GoldExperienceRequiemAddon.playerState(player)
                    .setReturnToZeroPresentationActive(active);
        }
    }

    static Entity sourceEntity() {
        Minecraft minecraft = Minecraft.getInstance();
        return active != null && minecraft.level != null
                ? minecraft.level.getEntity(
                        active.sourceEntityId())
                : null;
    }

    private static void updateDiagnostics(float partialTick) {
        if (active == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean ownerResolved = minecraft.level != null
                && minecraft.level.getPlayerByUUID(
                        active.owner()) != null;
        boolean sourceResolved = sourceEntity() != null;
        GerRtzDiagnostics.updateState(
                elapsedTicks,
                lifecycleAlpha(partialTick),
                ownerResolved,
                sourceResolved);
    }

    private static void clearActive() {
        if (active != null) {
            GerRtzDiagnostics.recordLoopSoundStopReceipt();
            setLocalPresentationFlag(active.owner(), false);
        }
        active = null;
        activeLevel = null;
        sustained = false;
        effectiveMode = Mode.OFF;
        elapsedTicks = 0;
        GerReturnToZeroPostEffect.reset();
        GerRtzDiagnostics.end();
    }
}
