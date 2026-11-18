package rotp.core.client.cosmos;

/**
 * One dead straight crack of a {@link CosmosPlatePlan}, relative to the plan's origin: its head leaves the start at the start tick
 * and runs to the end. The plate builder samples the ground along it, and the plate renderer draws a thin dark line just ahead of
 * the head that gives way to the real gap as the plates on either side part. Pure.
 */
public interface CosmosPlateCut {
    double startX();

    double startZ();

    /** The unit direction the head runs in. */
    double dirX();

    double dirZ();

    double length();

    float startTick();

    /** How far the head has run a number of ticks after its start. */
    float headDistance(float age);
}
