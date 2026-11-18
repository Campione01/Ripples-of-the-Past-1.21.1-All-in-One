package rotp.core.client.cosmos;

import java.util.List;

/**
 * The plan seam: which plate owns each column around an origin, and where every plate is at a tick, as pure maths of the tick.
 * The plate builder reads the partition and the tear order, the plate renderer and the far-terrain seam read the poses. A plan
 * has no client classes, so game tests can load it.
 *
 * <p>Ticks are the plan's own clock, with partial ticks. Coordinates relative to the origin are measured from the centre of the
 * origin's column; pivots are in world blocks.
 */
public interface CosmosPlatePlan {
    int originX();

    int originZ();

    /** How far the plates reach from the origin, in blocks. */
    int range();

    int plateCount();

    /** The plate owning a world column, or -1 beyond the outer edge. */
    int plateAt(int x, int z);

    /** The plate at a place relative to the origin, or -1 beyond the outer edge. */
    int plateAt(double dx, double dz);

    /** The corners of a plate's convex outline relative to the origin, counter-clockwise when x is right and z up. */
    double[] polygonX(int plate);

    double[] polygonZ(int plate);

    /** Where a plate's motion and rotation are measured from, in world blocks. */
    float pivotX(int plate);

    float pivotZ(int plate);

    /** How far a plate's centre lies from the origin. */
    float plateDistance(int plate);

    /** The tick at which a plate starts to move. */
    float startTick(int plate);

    /** The tick at which a plate's first columns go. */
    float tearStartTick(int plate);

    /** The tick by which a plate has gone entirely. */
    float retireTick(int plate);

    /** The share of a plate's quads that have gone at a tick: 0 until its tear starts, 1 once it has gone. */
    float tearShare(int plate, float tick);

    /** When a column of a plate goes relative to the plate's others, in 0 to about 1: the higher, the sooner. */
    float tearOrder(int plate, int dx, int dz);

    /** Fills {@code pose} for a plate at a tick. */
    void pose(int plate, float tick, CosmosPlatePose pose);

    /** The tick by which nothing of the plates is left. */
    float endTick();

    /** The unit vector the plan faces, relative to the origin; rising blocks favour it. */
    default double facingX() {
        return 1.0D;
    }

    default double facingZ() {
        return 0.0D;
    }

    /** The cracks drawn on the ground before the plates part; none by default. */
    default List<? extends CosmosPlateCut> cuts() {
        return List.of();
    }

    /** The law of the small blocks that rise from cracks and undersides, or null for a plan without them. */
    default DebrisLaw debris() {
        return null;
    }

    /** Hermite ease of 0 to 1, clamped. */
    static float smooth(float value) {
        float clamped = value <= 0.0F ? 0.0F : Math.min(value, 1.0F);
        return clamped * clamped * (3.0F - 2.0F * clamped);
    }

    /** How the rising blocks of a plan leave, move and go; ages are ticks since a block left its plate. */
    interface DebrisLaw {
        /** When a small block that may leave from {@code earliest} on does leave; {@code fraction} is its random 0 to 1. */
        float spawnTick(float earliest, float fraction);

        /** When a small block has gone; {@code fraction} is its random 0 to 1. */
        float endTick(float spawn, float distance, float fraction);

        /** How a small block from a crack or an underside speeds up as it rises. */
        float riseGrowth();

        /** How a loose block torn off a plate's top speeds up as it rises. */
        float looseRiseGrowth();

        /** A rising block's size as a share of its own. */
        float scale(float age, float tick, float end);

        /** How much of its drift speed a block has run. */
        float drift(float age);

        /** A rising block's height with its own speed and growth. */
        float rise(float speed, float growth, float age);
    }
}
