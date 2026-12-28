package rotp.addons.twoh.client.overwrite.inplace;

import rotp.addons.twoh.client.overwrite.line.TruthLines.Presence;

/**
 * How long the words stay when he looks at something else, while their target is out of sight, and once it is gone. Counts
 * client ticks. Pure.
 */
final class LinesPatience {
    /** What he looks at, as far as the words have to know it. */
    enum Gaze {
        TARGET,
        /** Something else, or nothing. */
        ELSEWHERE,
        /** Something else, and the words lie on it. */
        UNDER_THEM
    }

    /** They belong to what he looks at: when he has looked elsewhere for this long, they fold away. */
    static final int ELSEWHERE_TICKS = 20;
    /** The same where they lie on what he looks at now: at once, but for a crosshair that only slips over an edge. */
    static final int UNDER_THEM_TICKS = 3;
    /**
     * Words in which he is choosing stay wherever he looks, also when their target is out of sight, for this long. From then on
     * they are pale and take nothing, so that he does not write on what he does not see.
     */
    static final int BLIND_TICKS = 20;
    /** And after this many more they fold away. */
    static final int FOLD_TICKS = 40;
    /** What he is setting, or has just written, can still be read for this long once its target is gone. */
    static final int GONE_TICKS = 40;

    private int elsewhereTicks;
    private int underThemTicks;
    private int unseenTicks;
    private int goneTicks;

    /**
     * Once a tick.
     *
     * @param seen     whether he sees the target
     * @param choosing he is choosing something in the words, or in the strip in front of them
     * @param holds    he is setting a value, or it was only just written
     * @return whether the words stay
     */
    boolean tick(boolean seen, Gaze gaze, Presence presence, boolean choosing, boolean holds) {
        unseenTicks = seen ? 0 : unseenTicks + 1;
        elsewhereTicks = choosing || gaze == Gaze.TARGET ? 0 : elsewhereTicks + 1;
        underThemTicks = choosing || gaze != Gaze.UNDER_THEM ? 0 : underThemTicks + 1;
        goneTicks = presence == Presence.GONE ? goneTicks + 1 : 0;
        if (presence == Presence.LEFT) {
            return false;
        }
        return goneTicks > 0 ? holds && goneTicks <= GONE_TICKS : unseenTicks < BLIND_TICKS + FOLD_TICKS
                && elsewhereTicks < ELSEWHERE_TICKS && underThemTicks < UNDER_THEM_TICKS;
    }

    boolean blind() {
        return unseenTicks >= BLIND_TICKS || goneTicks > 0;
    }
}
