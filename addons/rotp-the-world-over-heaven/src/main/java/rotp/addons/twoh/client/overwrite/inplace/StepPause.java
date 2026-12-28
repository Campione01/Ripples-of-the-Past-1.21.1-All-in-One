package rotp.addons.twoh.client.overwrite.inplace;

/**
 * The right button after a step back beside a target. The next click may still be meant for the step that is done, and what
 * comes after the words is a blow of the Stand: until the button was let go and some time has passed since, a click counts
 * for nothing. Counts client ticks. Pure.
 */
final class StepPause {
    static final int TICKS = 10;

    private int left;
    private boolean held;

    /** @param held it was a step with the button, which is still down */
    void begin(boolean held) {
        left = TICKS;
        this.held = held;
    }

    /** A click. Returns whether it counts for nothing. It says as well that the button was let go since the last one. */
    boolean takes() {
        held = false;
        return left > 0;
    }

    void letGo() {
        held = false;
    }

    void tick() {
        if (!held && left > 0) {
            left--;
        }
    }
}
