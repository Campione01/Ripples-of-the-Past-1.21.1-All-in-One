package rotp.addons.madeinheaven.state;

/** What an acceleration session is: the Time System's climb, or the new universe's catch-up to T0. */
public enum TimeAccelerationKind {
    /** The climb to the end of the universe, in the Overworld; never saved. */
    CLIMB,
    /** The catch-up after a reset, driven by CatchUpCurve and saved in the universe's record. */
    CATCH_UP;

    public static TimeAccelerationKind byId(int id) {
        TimeAccelerationKind[] kinds = values();
        return id >= 0 && id < kinds.length ? kinds[id] : CLIMB;
    }
}
