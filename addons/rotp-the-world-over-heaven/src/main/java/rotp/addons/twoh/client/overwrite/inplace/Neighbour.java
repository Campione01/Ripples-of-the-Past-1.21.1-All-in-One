package rotp.addons.twoh.client.overwrite.inplace;

/**
 * Whether another creature stands where the words would be on one side of their target. One that only walks past does not
 * count, and a side it has left counts as free only after a while, so that the words do not go to and fro. Counts client
 * ticks. Pure.
 */
final class Neighbour {
    static final int COMES_TICKS = 10;
    static final int LEAVES_TICKS = 40;

    private boolean there;
    /** For how long it has been seen otherwise. */
    private int ticks;

    /** What is seen as the words come up counts at once. */
    void begin(boolean seen) {
        there = seen;
        ticks = 0;
    }

    void tick(boolean seen) {
        ticks = seen == there ? 0 : ticks + 1;
        if (ticks >= (seen ? COMES_TICKS : LEAVES_TICKS)) {
            begin(seen);
        }
    }

    boolean isThere() {
        return there;
    }
}
