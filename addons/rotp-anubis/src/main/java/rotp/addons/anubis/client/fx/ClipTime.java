package rotp.addons.anubis.client.fx;

import net.minecraft.util.Mth;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.strike.MoveView;

/**
 * Where on the timeline of its clip a move is. The clips are made for a hand of the usual pace; whoever strikes faster goes through
 * them faster. What lasts as long as a button is down goes round in its clip.
 */
public final class ClipTime {
    private static final int FLURRY_ROUND_TICKS = 12;
    static final int FLURRY_STROKE_TICKS = 3;
    private static final int GUARD_UP_TICKS = 4;
    private static final int GUARD_ROUND_TICKS = 40;

    /** The parts of a clip, in ticks. */
    private record Parts(float windUp, float stroke, float recovery) {}

    private static final Parts SLASH = new Parts(3, 1, 7);
    private static final Parts LAST_SLASH = new Parts(4, 1, 9);
    private static final int LAST_SLASH_STEP = 2;
    private static final Parts FLURRY = new Parts(0, FLURRY_ROUND_TICKS, 4);
    private static final Parts PHASING = new Parts(9, 1, 6);
    private static final Parts DRAW_SLASH = new Parts(11, 7, 10);

    private ClipTime() {}

    public static float of(MoveView move) {
        if (move.act() == HolderAct.GUARD) {
            float ticks = move.phaseTicks();
            return ticks < GUARD_UP_TICKS ? ticks : GUARD_UP_TICKS + (ticks - GUARD_UP_TICKS) % GUARD_ROUND_TICKS;
        }
        Parts parts = parts(move);
        float share = Mth.clamp(move.phaseTicks() / Math.max(1, move.phaseLengthTicks()), 0, 1);
        return switch (move.phase()) {
            case WINDUP -> share * parts.windUp;
            case PERFORM -> move.act() == HolderAct.FLURRY ? move.phaseTicks() % FLURRY_ROUND_TICKS : parts.windUp + share * parts.stroke;
            default -> parts.windUp + parts.stroke + share * parts.recovery;
        };
    }

    /** The clip of a Stand has a first round that comes out of its stance, and after it the one that goes on and on. */
    public static float ofStandInFlurry(MoveView move) {
        float ticks = move.phaseTicks();
        return ticks < FLURRY_ROUND_TICKS ? ticks : FLURRY_ROUND_TICKS + ticks % FLURRY_ROUND_TICKS;
    }

    /** Which of the strokes in a round, from 1, a Stand's flurry has stopped on that is coming back now. */
    public static int endedOnStroke(MoveView move) {
        int strokes = Mth.ceil(move.flurryTicks() / FLURRY_STROKE_TICKS);
        return strokes <= 0 ? 1 : (strokes - 1) % (FLURRY_ROUND_TICKS / FLURRY_STROKE_TICKS) + 1;
    }

    /** From that stroke back into its stance. */
    public static float afterFlurry(MoveView move) {
        return Mth.clamp(move.phaseTicks() / Math.max(1, move.phaseLengthTicks()), 0, 1) * FLURRY.recovery();
    }

    private static Parts parts(MoveView move) {
        return switch (move.act()) {
            case SLASH -> move.step() == LAST_SLASH_STEP ? LAST_SLASH : SLASH;
            case FLURRY -> FLURRY;
            case PHASING -> PHASING;
            case DRAW_SLASH -> DRAW_SLASH;
            default -> throw new IllegalArgumentException("No clip for " + move.act());
        };
    }
}
