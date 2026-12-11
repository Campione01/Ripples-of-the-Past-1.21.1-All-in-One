package rotp.addons.madeinheaven.client.cinematic;

import rotp.addons.madeinheaven.state.UniverseTimeline;

/**
 * What every client shows of the universe's end and birth at a server tick of the cinematic (DESIGN B.1), as pure
 * curves of it: the server's timeline (UniverseTimeline) is fixed, the cut always falls at the Big Bang's white peak,
 * and every client plays the same moment from the same start tick. {@code elapsed} is server ticks since the
 * cinematic began, partial ticks included.
 */
public final class CinematicTimeline {
    /** The sky drawn in place of the real one. */
    public enum Sky {
        REAL,
        BLACK_HOLE,
        BIG_BANG
    }

    public static final float LIGHT_END = UniverseTimeline.COMPRESSION_START;
    public static final float COMPRESSION_END = UniverseTimeline.VOID_START;
    public static final float VOID_END = UniverseTimeline.BIG_BANG_START;
    public static final float BIG_BANG_END = UniverseTimeline.FORMATION_START;
    public static final float FORMATION_END = UniverseTimeline.ARRIVAL_START;
    public static final float END = UniverseTimeline.END;
    /** The light's veil at its height, and how long it takes to clear once the compression begins. */
    public static final float VEIL_PEAK = 0.8F;
    public static final float VEIL_CLEARS = 20.0F;
    /** The black hole begins to form as the light clears and is whole by here. */
    public static final float HOLE_WHOLE = 110.0F;
    /** The void collapses to a point before the flash. */
    public static final float COLLAPSE_FROM = 190.0F;
    public static final float COLLAPSED = 205.0F;
    /** The white-out: up from here, whole from WHITE_FULL past the cut until WHITE_HOLD, gone by WHITE_GONE. */
    public static final float WHITE_FROM = 198.0F;
    public static final float WHITE_FULL = 208.0F;
    public static final float WHITE_HOLD = 224.0F;
    public static final float WHITE_GONE = 246.0F;
    /** The formation's last two seconds: days flicker past and slow down to the new dawn. */
    public static final float DAYS_FROM = FORMATION_END - 40.0F;
    public static final float DAYS_FLICKERED = 4.0F;
    /** The formation clock: real terrain comes back once the build wave has settled, or here at the latest. */
    public static final float FORMATION_SETTLED_AT_LATEST = DAYS_FROM - BIG_BANG_END;

    private CinematicTimeline() {}

    public static UniverseTimeline.Stage stageAt(float elapsed) {
        return UniverseTimeline.stageAt((long) Math.floor(elapsed));
    }

    /** The light engulfing everything at the start: a warm white veil over the screen, 0 to VEIL_PEAK. */
    public static float veil(float elapsed) {
        if (elapsed <= 0.0F || elapsed >= LIGHT_END + VEIL_CLEARS) {
            return 0.0F;
        }
        if (elapsed <= LIGHT_END) {
            return VEIL_PEAK * smooth(elapsed / LIGHT_END);
        }
        return VEIL_PEAK * (1.0F - smooth((elapsed - LIGHT_END) / VEIL_CLEARS));
    }

    /** Whether the light stands, from the cinematic's start until its veil has cleared: the post effect runs then. */
    public static boolean lightShows(float elapsed) {
        return elapsed >= 0.0F && elapsed < LIGHT_END + VEIL_CLEARS;
    }

    /** The Big Bang's white-out over the screen, 0 to 1; whole at the cut. */
    public static float whiteOut(float elapsed) {
        if (elapsed <= WHITE_FROM || elapsed >= WHITE_GONE) {
            return 0.0F;
        }
        if (elapsed < WHITE_FULL) {
            return smooth((elapsed - WHITE_FROM) / (WHITE_FULL - WHITE_FROM));
        }
        if (elapsed <= WHITE_HOLD) {
            return 1.0F;
        }
        return 1.0F - smooth((elapsed - WHITE_HOLD) / (WHITE_GONE - WHITE_HOLD));
    }

    public static Sky sky(float elapsed) {
        if (elapsed < LIGHT_END - 6.0F || elapsed >= WHITE_GONE) {
            return Sky.REAL;
        }
        return elapsed < COLLAPSED ? Sky.BLACK_HOLE : Sky.BIG_BANG;
    }

    /** How whole the black hole is, 0 to 1: it forms through the compression and collapses before the flash. */
    public static float hole(float elapsed) {
        if (elapsed <= LIGHT_END - 6.0F || elapsed >= COLLAPSED) {
            return 0.0F;
        }
        if (elapsed < COLLAPSE_FROM) {
            return smooth((elapsed - (LIGHT_END - 6.0F)) / (HOLE_WHOLE - (LIGHT_END - 6.0F)));
        }
        return 1.0F - smooth((elapsed - COLLAPSE_FROM) / (COLLAPSED - COLLAPSE_FROM));
    }

    /** The Big Bang's glow, 0 at the collapse to 1 as it has cooled into the first stars. */
    public static float bigBang(float elapsed) {
        return clamp((elapsed - COLLAPSED) / (WHITE_GONE - COLLAPSED));
    }

    /** InfallPlan's clock. */
    public static float infallTick(float elapsed) {
        return Math.max(0.0F, elapsed - LIGHT_END);
    }

    /** FormationPlan's clock. */
    public static float formationTick(float elapsed) {
        return Math.max(0.0F, elapsed - BIG_BANG_END);
    }

    /**
     * Whether the real terrain is drawn. It stays until the falling plates can take its place, and goes at the void
     * whatever happened; it comes back once the forming plates have settled ({@code settledTick} on the formation
     * clock), or at the days' flicker when they could not be built.
     */
    public static boolean terrainShown(float elapsed, boolean infallReady, boolean formationReady, float settledTick) {
        if (elapsed < LIGHT_END) {
            return true;
        }
        if (elapsed < COMPRESSION_END) {
            return !infallReady;
        }
        if (elapsed < BIG_BANG_END) {
            return false;
        }
        float back = formationReady ? Math.min(settledTick, FORMATION_SETTLED_AT_LATEST) : FORMATION_SETTLED_AT_LATEST;
        return formationTick(elapsed) >= back;
    }

    /** The far terrain beyond the plates: gone as the compression begins, the last to come back. */
    public static boolean farTerrainShown(float elapsed) {
        return elapsed < LIGHT_END || elapsed >= DAYS_FROM;
    }

    /** How many days ahead the sky is shown in the days' flicker, slowing to none at the formation's end. */
    public static float daysAhead(float elapsed) {
        if (elapsed < DAYS_FROM || elapsed >= FORMATION_END) {
            return 0.0F;
        }
        float rest = 1.0F - (elapsed - DAYS_FROM) / (FORMATION_END - DAYS_FROM);
        return DAYS_FLICKERED * rest * rest;
    }

    public static float smooth(float value) {
        float clamped = clamp(value);
        return clamped * clamped * (3.0F - 2.0F * clamped);
    }

    private static float clamp(float value) {
        return value <= 0.0F ? 0.0F : Math.min(value, 1.0F);
    }
}
