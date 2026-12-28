package rotp.addons.twoh.client.canonfx;

/**
 * For how long something has stood still because a stopped time holds what it is on; its own time is the frame's less that, and
 * goes on from where it was when time runs on. To be asked in every frame it is shown in. Pure.
 */
public final class HeldClock {
    private final boolean runsIfBegunInIt;
    private double stood;
    private double last = Double.NaN;
    private boolean runs;

    /**
     * @param runsIfBegunInIt what begins while time is stopped already runs until that stop is over: a write in stopped time is
     *                        to be seen by whoever writes it
     */
    public HeldClock(boolean runsIfBegunInIt) {
        this.runsIfBegunInIt = runsIfBegunInIt;
    }

    /**
     * @param now  the frame's time in ticks, with the partial tick; an earlier one than before changes nothing
     * @param held whether a stopped time holds it in this frame
     * @return the ticks it has stood still by now
     */
    public double stood(double now, boolean held) {
        if (Double.isNaN(last)) {
            runs = runsIfBegunInIt && held;
            last = now;
        }
        runs &= held;
        if (now > last) {
            stood += held && !runs ? now - last : 0.0;
            last = now;
        }
        return stood;
    }

    /** When it was last asked, by the frame's time. */
    double lastAsked() {
        return last;
    }
}
