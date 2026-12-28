package rotp.addons.anubis.strike;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import rotp.addons.anubis.api.HolderAct;
import rotp.core.powersystem.entityaction.ActionPhase;

/** The moves with the blade: how long each takes, what it asks of whoever makes it, and which others it gives way to. */
enum Move {
    /** Three slashes that flow into one another. */
    SLASH(HolderAct.SLASH, Stroke.SLASHES, 10, 0, 1, new Timeline(3, 1, 7), new Timeline(3, 1, 7), new Timeline(4, 1, 9)),
    /** Its stamina is for each stroke. */
    FLURRY(HolderAct.FLURRY, List.of(Stroke.FLURRY), 5, 0, 0.8F, new Timeline(0, Timeline.HELD_TICKS, 4)),
    /** What it takes depends on what comes at it. */
    GUARD(HolderAct.GUARD, List.of(), 0, 0, 0.5F, new Timeline(0, Timeline.HELD_TICKS, 0)),
    PHASING(HolderAct.PHASING, List.of(Stroke.PHASING), 60, 6 * 20, 0.4F, new Timeline(9, 1, 6)),
    DRAW_SLASH(HolderAct.DRAW_SLASH, List.of(Stroke.DRAW_SLASH), 75, 9 * 20, 0.4F, new Timeline(11, Timeline.DASH_TICKS, 6));

    /**
     * The parts of a move in ticks, for a blade that strikes {@link #USUAL_STROKES_PER_SECOND} times a second.
     *
     * @param strokeTicks one for a single stroke; for the others how long they may go on
     */
    record Timeline(int windUpTicks, int strokeTicks, int recoveryTicks) {
        /** Longer than anybody holds a button. */
        static final int HELD_TICKS = 72_000;
        static final int DASH_TICKS = 5;
        /** Our antique sword in the hand of a player, without anything added. */
        private static final float USUAL_STROKES_PER_SECOND = 1.8F;
        /** However fast the body, everybody must be able to see the stroke coming; however slow, it does not fall asleep. */
        private static final float SHORTEST_SHARE = 0.5F;
        private static final float LONGEST_SHARE = 1.5F;

        static int paced(int ticks, float strokesPerSecond) {
            float share = Mth.clamp(USUAL_STROKES_PER_SECOND / strokesPerSecond, SHORTEST_SHARE, LONGEST_SHARE);
            return ticks == 0 ? 0 : Math.max(Math.round(ticks * share), 1);
        }
    }

    private final HolderAct act;
    private final List<Stroke> strokes;
    private final float staminaPoints;
    private final int restTicks;
    private final float walkShare;
    private final List<Timeline> timelines;

    Move(HolderAct act, List<Stroke> strokes, float staminaPoints, int restTicks, float walkShare, Timeline... timelines) {
        this.act = act;
        this.strokes = strokes;
        this.staminaPoints = staminaPoints;
        this.restTicks = restTicks;
        this.walkShare = walkShare;
        this.timelines = List.of(timelines);
    }

    /** Null for everything a holder can ask that is no move with the blade. */
    @Nullable
    static Move of(HolderAct act) {
        for (Move move : values()) {
            if (move.act == act) {
                return move;
            }
        }
        return null;
    }

    HolderAct act() {
        return act;
    }

    /** The same as that of its strokes, so that clip, sound and damage go by one name. */
    ResourceLocation id() {
        return strokes.isEmpty() ? Stroke.move("guard") : strokes.getFirst().shape().move();
    }

    /** How many different strokes follow one another. */
    int steps() {
        return timelines.size();
    }

    Timeline timeline(int step) {
        return timelines.get(step);
    }

    /** Null for the guard. */
    @Nullable
    Stroke stroke(int step) {
        return strokes.isEmpty() ? null : strokes.get(step);
    }

    float staminaPoints() {
        return staminaPoints;
    }

    int restTicks() {
        return restTicks;
    }

    /** How fast its body can walk until it has struck, as a share of its usual pace. */
    float walkShare() {
        return walkShare;
    }

    /** Whether it ends at once when the body wants this instead. Otherwise that waits until it is over. */
    boolean givesWayTo(Move other, ActionPhase phase) {
        return switch (this) {
            case GUARD -> true;
            case FLURRY -> other != SLASH && other != FLURRY;
            case SLASH -> other == GUARD ? phase != ActionPhase.PERFORM : other != SLASH && phase == ActionPhase.RECOVERY;
            case PHASING, DRAW_SLASH -> false;
        };
    }
}
