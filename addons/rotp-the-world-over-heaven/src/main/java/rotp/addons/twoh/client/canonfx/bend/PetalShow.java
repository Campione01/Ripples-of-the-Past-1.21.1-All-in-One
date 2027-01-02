package rotp.addons.twoh.client.canonfx.bend;

/**
 * How a rewritten and an erased body go, as the owner chose it (sheet 152b): the body's own colours are drawn to its middle in
 * petals and turn there; an erased one's outline is drawn there too and closes. The body is not dyed; the faint motes that hang
 * in the air after an erased one are EraseMotes'. The shape of it is bend_petals.fsh's. Times in ticks since it began. Not client-only, so that the game-test server can check it.
 */
public final class PetalShow {
    /** An erased body is gone, whatever its size. */
    public static final int VANISH_TICKS = 7;
    /** A write that leaves the body where it is. */
    static final double WRITE_TICKS = 8.0;
    private static final double WRITE_STRENGTH = 0.45;
    private static final float TICKS_PER_SECOND = 20.0F;

    private PetalShow() {}

    /** How far the colours of an erased body have turned, 0 to 1. */
    static float turned(double ticks) {
        return MarkShow.smooth(0.0F, 0.16F, (float) ticks / TICKS_PER_SECOND);
    }

    /** How far its outline has closed, 0 to 1. */
    static float closed(double ticks) {
        return MarkShow.smooth(0.12F, 0.36F, (float) ticks / TICKS_PER_SECOND);
    }

    /**
     * What an erased body shows {@code ticks} after its start when it stood whole for the first {@code waited} of them: the whole
     * course, a little faster, and over at the same time as without the wait.
     */
    static double caughtUp(double ticks, double waited) {
        return Math.max(ticks - waited, 0.0) * VANISH_TICKS / (VANISH_TICKS - waited);
    }

    /** How far the colours of a body that is only written on have turned: up and back, 0 before and after. */
    static float written(double ticks) {
        return ticks > 0.0 && ticks < WRITE_TICKS ? (float) (WRITE_STRENGTH * Math.sin(Math.PI * ticks / WRITE_TICKS)) : 0.0F;
    }

    /** The size of an erased body's copy that is drawn in the world and not bent, 1 to 0. */
    public static float left(double ticks) {
        return ticks < 0.0 ? 1.0F : 1.0F - closed(ticks);
    }
}
