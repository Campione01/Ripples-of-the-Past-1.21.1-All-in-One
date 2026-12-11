package rotp.addons.kingcrimson.shatter;

import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;

/**
 * Where an erase's shatter timeline starts on the eraser's client. The key's own erase breaks the ground up under the
 * fading activation flash; the passive's erase (owner 2026-11-07) and a Swift re-entry of a suspended one (R773
 * TS-SUSPEND, D07/D08) come in settled: every plate, crest and drifting block already gone, no shake, no wait for a flash
 * they do not have. The far field reads the same timeline, so it is settled with it.
 */
public final class KingCrimsonShatterEntry {
    /** The timeline starts as the activation flash fades, about here: the wind must not run under it. */
    public static final int TICKS_UNDER_THE_FLASH = 4;
    /** A late build takes this much of its wait out of the first ticks, in which hardly anything has started to move yet. */
    public static final int MOST_CAUGHT_UP_TICKS = 2;

    private KingCrimsonShatterEntry() {}

    /** Whether this erase comes in settled: the passive's, or a Swift re-entry. */
    public static boolean settled(KingCrimsonTemporalState state) {
        return settled(state.eraseKind().isPassive(), state.isSwiftErase());
    }

    public static boolean settled(boolean passive, boolean swift) {
        return passive || swift;
    }

    /** The ticks a session waits, built, before its timeline runs: the flash's, or none for a settled erase. */
    public static int waitTicks(boolean settled) {
        return settled ? 0 : TICKS_UNDER_THE_FLASH;
    }

    /** The timeline tick its first running tick advances from, after {@code heldTicks} ticks of the session. */
    public static int firstTick(boolean settled, int heldTicks) {
        return settled
                ? (int) Math.ceil(KingCrimsonShatterPlan.END_TICK)
                : Math.min(MOST_CAUGHT_UP_TICKS, heldTicks - TICKS_UNDER_THE_FLASH - 1);
    }
}
