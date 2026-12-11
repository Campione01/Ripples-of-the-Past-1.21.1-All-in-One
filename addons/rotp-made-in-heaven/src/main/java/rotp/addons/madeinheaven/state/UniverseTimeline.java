package rotp.addons.madeinheaven.state;

/**
 * The server's fixed cinematic timeline, in ticks from its start tick (DESIGN B.1): every client plays the same
 * stages from the same tick, whatever its own speed setting, and the cut always falls at the Big Bang's white peak.
 * The world is held quiet until {@link #ARRIVAL_START}; the catch-up's clock starts at {@link #END}. Plain arithmetic,
 * so the contract runs it.
 */
public final class UniverseTimeline {
    public static final int LIGHT_TICKS = 30;
    public static final int COMPRESSION_TICKS = 100;
    public static final int VOID_TICKS = 60;
    public static final int BIG_BANG_TICKS = 50;
    /** The white-out's peak, into the Big Bang. */
    public static final int BIG_BANG_PEAK = 20;
    public static final int FORMATION_TICKS = 240;
    public static final int ARRIVAL_TICKS = 30;

    public static final int COMPRESSION_START = LIGHT_TICKS;
    public static final int VOID_START = COMPRESSION_START + COMPRESSION_TICKS;
    public static final int BIG_BANG_START = VOID_START + VOID_TICKS;
    public static final int CUT_TICK = BIG_BANG_START + BIG_BANG_PEAK;
    public static final int FORMATION_START = BIG_BANG_START + BIG_BANG_TICKS;
    public static final int ARRIVAL_START = FORMATION_START + FORMATION_TICKS;
    public static final int END = ARRIVAL_START + ARRIVAL_TICKS;

    public enum Stage {
        /** S1: bright light engulfs everything living. */
        LIGHT,
        /** S2: the terrain falls into a black hole where the sky was. */
        COMPRESSION,
        /** S3: the void with life. */
        VOID,
        /** S4: the Big Bang; the cut happens at its white peak. */
        BIG_BANG,
        /** S5: the world forms around the arrival point. */
        FORMATION,
        /** S6: the new dawn. */
        ARRIVAL,
        /** Outside the cinematic. */
        NONE
    }

    private UniverseTimeline() {}

    public static Stage stageAt(long elapsed) {
        if (elapsed < 0L || elapsed >= END) {
            return Stage.NONE;
        }
        if (elapsed < COMPRESSION_START) {
            return Stage.LIGHT;
        }
        if (elapsed < VOID_START) {
            return Stage.COMPRESSION;
        }
        if (elapsed < BIG_BANG_START) {
            return Stage.VOID;
        }
        if (elapsed < FORMATION_START) {
            return Stage.BIG_BANG;
        }
        return elapsed < ARRIVAL_START ? Stage.FORMATION : Stage.ARRIVAL;
    }

    /** Whether the world is held quiet at this point of the cinematic: mobs paused, players locked and unhurt. */
    public static boolean holdsWorld(long elapsed) {
        return elapsed >= 0L && elapsed < ARRIVAL_START;
    }
}
