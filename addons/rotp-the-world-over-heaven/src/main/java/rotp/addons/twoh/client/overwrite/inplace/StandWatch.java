package rotp.addons.twoh.client.overwrite.inplace;

/**
 * Notices when his Stand is called back. It has to have been out before that: the press that opens something may be the one
 * that calls it.
 */
final class StandWatch {
    private boolean out;

    /** Asked once a tick or a frame. */
    boolean calledBack() {
        boolean now = InPlace.standOut();
        boolean back = out && !now;
        out |= now;
        return back;
    }
}
