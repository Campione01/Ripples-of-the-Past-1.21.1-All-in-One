package rotp.addons.twoh.fx;

/**
 * What the client needs of a bolt of The World Over Heaven's lightning (CANON-FX.md 3.1, A1; 13.1): the bolt entity type
 * {@code rotp_twoh:twoh_bolt} implements this from its synced data, set at the cast.
 */
public interface TwohBoltColour {
    /** {@link #twohCastId()} of a bolt that is not part of a cluster cast. */
    int NO_CAST = -1;

    /** True for a red bolt (the holder had most of the Saint's Corpse at the cast), false for the usual yellow. */
    boolean twohRed();

    /** The sky end's horizontal offset from the ground point, in blocks, x; 0 and 0 = an upright bolt. */
    default float twohSkyOffsetX() {
        return 0.0F;
    }

    /** The sky end's horizontal offset from the ground point, in blocks, z. */
    default float twohSkyOffsetZ() {
        return 0.0F;
    }

    /** The cluster cast this bolt belongs to, the same for all its bolts; {@link #NO_CAST} for any other bolt. */
    default int twohCastId() {
        return NO_CAST;
    }

    /** This bolt's place in its cast, 0 to {@link #twohCastCount()} - 1. */
    default int twohCastIndex() {
        return 0;
    }

    /** How many bolts the cast has. */
    default int twohCastCount() {
        return 1;
    }

    /** The cast's centre minus this bolt's ground point, in blocks, x. */
    default float twohCastCentreX() {
        return 0.0F;
    }

    /** The cast's centre minus this bolt's ground point, in blocks, y. */
    default float twohCastCentreY() {
        return 0.0F;
    }

    /** The cast's centre minus this bolt's ground point, in blocks, z. */
    default float twohCastCentreZ() {
        return 0.0F;
    }

    /** The cast's radius R in blocks (the ground points lie within it): the size of the centre's flash; 0 = unknown. */
    default float twohCastRadius() {
        return 0.0F;
    }
}
