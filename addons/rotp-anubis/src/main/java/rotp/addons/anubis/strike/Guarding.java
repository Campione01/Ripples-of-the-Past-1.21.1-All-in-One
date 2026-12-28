package rotp.addons.anubis.strike;

import rotp.addons.anubis.api.Wielder;

/** How the blade is held against blows at this moment. Server only. */
public enum Guarding {
    NO,
    /** Up, for as long as the button is down. */
    UP,
    /** It has just come up against something: whatever arrives now meets it in full swing. */
    JUST_UP;

    private static final int JUST_UP_TICKS = 5;

    public static Guarding of(Wielder wielder) {
        RunningMove running = RunningMove.of(wielder.body());
        if (running == null || running.move() != Move.GUARD || !running.isOf(wielder.grip())) {
            return NO;
        }
        return running.strikesOut() && running.getPhaseTick() < JUST_UP_TICKS ? JUST_UP : UP;
    }

    /**
     * They have not got the strength to hold it against a blow: it goes down, and comes up again only when they raise it anew.
     * Nothing when it is not up.
     */
    public static void breakDown(Wielder wielder) {
        BladeMoves.breakGuard(wielder);
    }
}
