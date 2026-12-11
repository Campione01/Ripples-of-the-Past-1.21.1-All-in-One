package rotp.addons.madeinheaven.state;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.madeinheaven.network.CriticalPointPayload;

/**
 * The client's copy of the universe, as the last UniverseStatePayload left it (sent on login, on a change of
 * dimension and on every change of stage). Plain data, so common code may read it on the client side.
 */
public final class UniverseClientState {
    public static final Snapshot EMPTY = new Snapshot(0, 0L, UniverseStage.NONE, null, 0L, false, false,
            CinematicKind.NONE, 0L, 0.0F);

    private static volatile Snapshot current = EMPTY;
    private static volatile CriticalPointPayload criticalPoint = CriticalPointPayload.INACTIVE;

    private UniverseClientState() {}

    public static Snapshot get() {
        return current;
    }

    public static void apply(Snapshot snapshot) {
        current = snapshot == null ? EMPTY : snapshot;
    }

    public static CriticalPointPayload criticalPoint() {
        return criticalPoint;
    }

    public static void applyCriticalPoint(CriticalPointPayload payload) {
        criticalPoint = payload;
    }

    public static void reset() {
        current = EMPTY;
        criticalPoint = CriticalPointPayload.INACTIVE;
    }

    public record Snapshot(
            int epoch,
            long skySeed,
            UniverseStage stage,
            @Nullable UUID ownerUuid,
            long t0,
            boolean catchUpRunning,
            boolean catchUpPending,
            CinematicKind cinematicKind,
            long cinematicStart,
            float catchUpProgress) implements UniverseView {
        @Override
        public boolean blocksClimb() {
            return criticalPoint.phase() != CriticalPointPayload.Phase.INACTIVE || UniverseView.super.blocksClimb();
        }
    }
}
