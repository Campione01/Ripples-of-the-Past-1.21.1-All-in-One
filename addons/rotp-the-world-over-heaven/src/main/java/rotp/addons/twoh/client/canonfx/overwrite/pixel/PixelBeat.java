package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import rotp.addons.twoh.client.canonfx.HeldClock;

/**
 * The time by which the frames of one picture follow one another: the level's, but it stands while all the picture shows stands
 * still in a stopped time. Render thread only.
 */
final class PixelBeat {
    /** For what a picture does not have. */
    static final float NONE = Float.NaN;

    private final HeldClock clock = new HeldClock(false);
    private float writeAge = NONE;
    private float blowAge = NONE;

    /**
     * Once a frame.
     *
     * @param now      the frame's time, in ticks
     * @param held     whether what it is on is held
     * @param writeAge the age in ticks of the write on it, as is {@code blowAge} of the blow, or {@link #NONE}: one that has
     *                 begun in the stop goes on, and the picture with it
     */
    double now(double now, boolean held, float writeAge, float blowAge) {
        boolean stands = held && Float.compare(writeAge, this.writeAge) == 0 && Float.compare(blowAge, this.blowAge) == 0;
        this.writeAge = writeAge;
        this.blowAge = blowAge;
        return now - clock.stood(now, stands);
    }
}
