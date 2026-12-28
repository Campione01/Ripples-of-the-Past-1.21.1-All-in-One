package rotp.addons.twoh.client.overwrite.inplace;

import rotp.addons.twoh.client.overwrite.line.LineControl;

/**
 * The rows of the picking window's grid: as many in sight as the thing has, {@link #MOST} of them if it has more, fewer where
 * the settings below need the room. A search leaves fewer to scroll through, but the window keeps its size.
 */
final class PickRows {
    static final int MOST = 4;

    private int whole;
    private int listed;
    private int given;

    void list(int entries, boolean searching) {
        listed = Math.ceilDiv(entries, LineControl.Window.COLUMNS);
        given = 0;
        if (!searching) {
            whole = listed;
        }
    }

    /** From now until the next {@link #list}: so many rows of settings stand below. All but one of them take a row from here. */
    void above(int settingRows) {
        given = Math.clamp(settingRows - 1, 0, MOST - 1);
    }

    int inSight() {
        return Math.clamp(whole, 1, MOST - given);
    }

    /** Whether the window has room for a scroll bar. */
    boolean overflow() {
        return whole > inSight();
    }

    /** The row at the top when it is scrolled all the way down. */
    int last() {
        return Math.max(0, listed - inSight());
    }
}
