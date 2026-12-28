package rotp.addons.madeinheaven.state;

import java.util.UUID;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.api.UniverseEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The new universe's catch-up (DECISIONS rounds 4 and 5): after the cinematic, the owner's acceleration drives the
 * date along CatchUpCurve to T0, in the crossing climb's mode and, by default, in every dimension. The user may stop
 * it early (the Time System's clear); more than five seconds offline is such a stop, and so is the loss of Made in
 * Heaven. A stopped universe stays incomplete across sessions; its owner's next acceleration starts the curve again
 * from slow, still to T0. Reaching T0 by any means completes it. The world's ticks run under the governor; the date
 * never does.
 */
public final class CatchUpService {
    /** Owner, round 5: more than five seconds offline counts as a manual stop. */
    public static final int OFFLINE_STOP_TICKS = 100;

    private CatchUpService() {}

    /** Server tick, after the climb's: the catch-up's own step. */
    static void tick(MinecraftServer server, UniverseSavedData data) {
        if (data.stage() != UniverseStage.CATCH_UP || !data.cutDone()) {
            return;
        }
        if (data.catchUpPending()) {
            if (data.cinematicKind() == CinematicKind.RESET
                    && UniverseResetService.cinematicElapsed(server, data) < UniverseTimeline.END) {
                return;
            }
            start(server, data);
        }
        ServerLevel overworld = server.overworld();
        if (!data.catchUpRunning()) {
            if (overworld.getDayTime() >= data.t0()) {
                UniverseResetService.complete(server, data);
            }
            return;
        }
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(overworld);
        UUID ownerUuid = data.ownerUuid();
        ServerPlayer owner = ownerUuid != null ? server.getPlayerList().getPlayer(ownerUuid) : null;
        if (owner == null) {
            if (state.isCatchUp()) {
                TimeAccelerationService.clear(overworld, TimeAccelerationService.ClearReason.OWNER_LOGOUT);
            }
            // After a start the five seconds wait for the first player: a single-player host joins his own
            // server only once it ticks.
            boolean counting = data.ownerSeenSinceStart || !server.getPlayerList().getPlayers().isEmpty();
            if (counting && ++data.ownerOfflineTicks > OFFLINE_STOP_TICKS) {
                stop(server, data, UniverseEvent.StopReason.OFFLINE);
            }
            return;
        }
        data.ownerOfflineTicks = 0;
        data.ownerSeenSinceStart = true;
        if (!owner.isAlive()) {
            return;
        }
        if (!TimeAccelerationService.stillOwnsStandPower(owner)) {
            stop(server, data, UniverseEvent.StopReason.STAND_LOSS);
            return;
        }
        CatchUpCurve curve = data.curve();
        if (!state.hasSession()) {
            state.beginCatchUp(owner.getUUID(), data.mode(),
                    MadeInHeavenServerConfig.universe().catchUpAllDimensions());
            state.recordStart(data.t0());
            state.advance(curve.worldPhase(data.curveTick()));
            state.setClockRate(curve.step(data.curveTick()));
            TimeAccelerationService.playLoopSounds(owner.serverLevel(), owner);
            TimeAccelerationService.syncAll(server, state);
        }
        if (overworld.getDayTime() >= data.t0()) {
            UniverseResetService.complete(server, data);
            return;
        }
        TimeStopState timeStop = overworld.getData(ModDataAttachmentTypes.TIME_STOP);
        TimeAccelerationService.shortenTimeStops(overworld, state, timeStop);
        TimeLagService.reconcileAttributes(server.getPlayerList().getPlayers());
        long tick = data.curveTick();
        // 1.16 onAccelerate: nothing advances while the owner stands in stopped time.
        TimeStopState ownerTimeStop = owner.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP);
        if (ownerTimeStop.isTimeStopped(owner)) {
            if (state.setClockRate(0L)) {
                TimeAccelerationService.syncAll(server, state);
            }
            TimeAccelerationService.setCatchUpDayTime(server, state, data.curveStart() + curve.position(tick));
            return;
        }
        int phase = state.phase();
        long next = tick + 1L;
        data.stepCurve(next);
        TimeAccelerationService.setCatchUpDayTime(server, state, data.curveStart() + curve.position(next));
        int nextPhase = curve.worldPhase(next);
        state.advance(nextPhase == 0 ? phase : nextPhase);
        state.aging.tick(server, state, curve.step(tick));
        govern(server, data, state);
        TimeAccelerationService.tickAcceleratedWeather(overworld, state, phase);
        TimeAccelerationService.ownerTick(owner, phase);
        if (next >= curve.length()) {
            UniverseResetService.complete(server, data);
            return;
        }
        if (state.setClockRate(curve.step(next)) || state.phase() != phase) {
            TimeAccelerationService.syncAll(server, state);
        }
    }

    private static void govern(MinecraftServer server, UniverseSavedData data, TimeAccelerationState state) {
        int multiplier = state.multiplier();
        if (data.curveTick() % CatchUpGovernor.WINDOW_TICKS == 0L) {
            data.governor.sample(server.getAverageTickTimeNanos() / 1.0E6D,
                    MadeInHeavenServerConfig.universe().catchUpTickBudgetMillis(), multiplier);
        }
        state.govern(data.governor.govern(multiplier));
    }

    /** The curve from today's date to T0, growth from slow: after the cinematic, after a restart, or resumed. */
    static void start(MinecraftServer server, UniverseSavedData data) {
        long now = server.overworld().getDayTime();
        CatchUpCurve curve = CatchUpCurve.plan(data.t0() - now,
                MadeInHeavenServerConfig.universe().catchUpMaxTicks());
        data.startCurve(now, curve);
        UniverseResetService.syncAll(server);
        if (data.ownerUuid() != null) {
            NeoForge.EVENT_BUS.post(new UniverseEvent.CatchUpStarted(server, data.ownerUuid()));
        }
    }

    /** The owner's Time System on an incomplete universe: its catch-up starts again from slow. */
    static boolean resume(ServerPlayer owner) {
        MinecraftServer server = owner.getServer();
        UniverseSavedData data = UniverseSavedData.get(server);
        if (!data.awaitsCatchUpBy(owner.getUUID())) {
            return false;
        }
        start(server, data);
        return true;
    }

    /** Stopped before T0: the world's rates go back to 1, the dead are reborn, the universe stays incomplete. */
    static void stop(MinecraftServer server, UniverseSavedData data, UniverseEvent.StopReason reason) {
        if (!data.catchUpRunning() && !data.catchUpPending()) {
            return;
        }
        data.stopCatchUp();
        endSession(server);
        RebirthService.rebirthDue(server, data);
        UniverseResetService.syncAll(server);
        NeoForge.EVENT_BUS.post(new UniverseEvent.CatchUpStopped(server, reason));
    }

    static void endSession(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        if (MadeInHeavenAddon.accelerationState(overworld).isCatchUp()) {
            TimeAccelerationService.clear(overworld, TimeAccelerationService.ClearReason.UNIVERSE_RESET);
        }
    }

    /**
     * The session's ends as TimeAccelerationService knows them: the clear stops the catch-up; a logout or a server
     * stop only ends the session (the five seconds, or the restart, decide); a change of dimension is nothing; a death
     * is the second reset's (UniverseResetService.onPlayerDeath, which comes first).
     */
    static void onOwnerEnd(MinecraftServer server, TimeAccelerationService.ClearReason reason) {
        UniverseSavedData data = UniverseSavedData.get(server);
        switch (reason) {
            case MANUAL -> stop(server, data, UniverseEvent.StopReason.MANUAL);
            case NULLIFIED -> stop(server, data, UniverseEvent.StopReason.NULLIFIED);
            case STAND_LOSS, OWNER_INVALID -> stop(server, data, UniverseEvent.StopReason.STAND_LOSS);
            case DIMENSION_CHANGE -> {
            }
            default -> endSession(server);
        }
    }
}
