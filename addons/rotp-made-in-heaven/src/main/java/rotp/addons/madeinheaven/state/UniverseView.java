package rotp.addons.madeinheaven.state;

import java.util.UUID;

import javax.annotation.Nullable;

/**
 * What both sides know of the universe: the server's saved record, or the client's last snapshot of it
 * (UniverseStatePayload). MadeInHeavenAddon.universe(level) returns the one of the level's side.
 */
public interface UniverseView {
    /** Which universe: 0 until the first cut, one more at each cut. */
    int epoch();

    /** The star field's seed of this universe; 0 in the first one. */
    long skySeed();

    UniverseStage stage();

    /** The Made in Heaven user of the reset under way or last made; null before any. */
    @Nullable
    UUID ownerUuid();

    /** The day time the new universe catches up with. */
    long t0();

    /** The catch-up's acceleration runs now. */
    boolean catchUpRunning();

    /** The catch-up starts by itself once the cinematic is over. */
    boolean catchUpPending();

    CinematicKind cinematicKind();

    /** The server game time the cinematic started at. */
    long cinematicStart();

    /** The catch-up's progress from the curve's start to T0, 0 to 1. */
    float catchUpProgress();

    /** A stopped catch-up waits for this user's next acceleration. */
    default boolean awaitsCatchUpBy(UUID user) {
        return stage() == UniverseStage.CATCH_UP && !catchUpRunning() && !catchUpPending()
                && user.equals(ownerUuid());
    }

    /** No climb may start: the cinematic or a catch-up is under way. */
    default boolean blocksClimb() {
        return stage().underWay();
    }
}
