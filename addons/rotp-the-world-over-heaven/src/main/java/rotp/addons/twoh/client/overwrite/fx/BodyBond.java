package rotp.addons.twoh.client.overwrite.fx;

/**
 * What ties a flare to the body it is on: it goes out as that body dies, and is gone as the body leaves the client's level.
 * What is shown at a place is not tied ({@link FxStyle#goesWithItsBody}).
 */
final class BodyBond {
    /** So long the flame on a dying body takes to go out. */
    static final int GOES_OUT_TICKS = 4;
    private static final long NEVER = Long.MIN_VALUE;

    private final boolean tied;
    private long diedAt = NEVER;
    private boolean gone;

    BodyBond(boolean tied) {
        this.tied = tied;
    }

    /** The first time counts. */
    void died(long gameTime) {
        if (diedAt == NEVER) {
            diedAt = gameTime;
        }
    }

    void left() {
        gone = true;
    }

    /** How much of the flare is left, 0 to 1. */
    float share(long gameTime, float partialTick) {
        if (!tied) {
            return 1F;
        }
        if (gone) {
            return 0F;
        }
        return diedAt == NEVER ? 1F : FxMath.clamp01(1F - (gameTime - diedAt + partialTick) / GOES_OUT_TICKS);
    }
}
