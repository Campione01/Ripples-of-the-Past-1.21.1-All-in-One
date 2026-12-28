package rotp.addons.anubis.client.fx;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.host.Hosts;

/**
 * What the arms do with the sword besides its strokes: out of the scabbard and back, a blow turned aside, two swords crossed. The body
 * that everybody sees and the hand before one's own eyes both go by it.
 *
 * @param hand the one with the sword
 * @param ticks how far it has got, on the timeline of its clip
 */
public record Gesture(Kind kind, InteractionHand hand, float ticks) {
    public enum Kind {
        /** Of both arms. */
        CROSSED,
        PARRY,
        DRAW,
        SHEATHE,
        GUARD_DOWN;

        /** What its clip is called, without the arm. */
        public String clip() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    // On the timelines of the clips.
    private static final float CROSSED_UP_TICKS = 5;
    private static final float CROSSED_HELD_TO_TICKS = 28;
    private static final float CROSSED_DOWN_FROM_TICKS = 31;
    private static final float HAND_ON_HILT_TICKS = 2;
    private static final float POINT_IN_MOUTH_TICKS = 2.5F;
    private static final float HOME_TICKS = Moment.SHEATHED.ticks() - Moment.AFTER_THE_CLICK_TICKS;

    /** Once it gives in. */
    static final float GOES_HOME_IN_TICKS = 2;

    /** What this body does now, or null. A Stand only parries: everything else is its user's doing. */
    @Nullable
    public static Gesture of(LivingEntity body, float partialTick) {
        Mood mood = Moods.known(body);
        InteractionHand hand = mood == null ? null : SwordHand.of(body);
        if (hand == null) {
            return null;
        }
        boolean holder = mood.holder() == body;
        float crossed = holder ? crossedTicks(mood, partialTick) : -1;
        if (crossed >= 0) {
            return new Gesture(Kind.CROSSED, hand, crossed);
        }
        float parried = mood.since(Moment.PARRIED, partialTick);
        if (parried >= 0) {
            return new Gesture(Kind.PARRY, hand, parried);
        }
        Gesture withScabbard = holder && Hosts.kindOf(body.getItemInHand(hand)).hasScabbard() ? withScabbard(mood, hand, partialTick) : null;
        float guard = holder ? mood.since(Moment.GUARD_ENDS, partialTick) : -1;
        return withScabbard == null && guard >= 0 ? new Gesture(Kind.GUARD_DOWN, hand, guard) : withScabbard;
    }

    @Nullable
    private static Gesture withScabbard(Mood mood, InteractionHand hand, float partialTick) {
        float drawn = mood.since(Moment.DRAWN, partialTick);
        if (drawn >= 0) {
            return new Gesture(Kind.DRAW, hand, drawn);
        }
        float stuck = mood.since(Moment.STUCK, partialTick);
        if (stuck >= 0) {
            return new Gesture(Kind.DRAW, hand, Math.min(Math.min(stuck, HAND_ON_HILT_TICKS), Moment.STUCK.ticks() - stuck));
        }
        float home = mood.since(Moment.SHEATHED, partialTick);
        if (home >= 0) {
            return new Gesture(Kind.SHEATHE, hand, home);
        }
        home = mood.since(Moment.SHEATHED_AGAINST_ITS_WILL, partialTick);
        return home >= 0 ? new Gesture(Kind.SHEATHE, hand, reluctantTicks(home)) : null;
    }

    /** It stops half way, and goes home when it has to. */
    private static float reluctantTicks(float since) {
        float left = Moment.SHEATHED_AGAINST_ITS_WILL.ticks() - Moment.AFTER_THE_CLICK_TICKS - since;
        if (left <= 0) {
            return HOME_TICKS - left;
        }
        return left < GOES_HOME_IN_TICKS ? Mth.lerp(left / GOES_HOME_IN_TICKS, HOME_TICKS, POINT_IN_MOUTH_TICKS)
                : Math.min(since, POINT_IN_MOUTH_TICKS);
    }

    private static float crossedTicks(Mood mood, float partialTick) {
        float crossing = mood.since(Moment.CROSSING, partialTick);
        if (crossing >= 0) {
            return Math.min(crossing, CROSSED_HELD_TO_TICKS);
        }
        float over = mood.since(Moment.UNCROSSED, partialTick);
        return over < 0 ? -1 : CROSSED_DOWN_FROM_TICKS + over;
    }

    /** How far the arms that come down again would have got if they had been up all the way, in ticks of {@link Moment#UNCROSSED}. */
    static int skippedTicks(float crossedForTicks) {
        return Math.round((1 - Mth.clamp(crossedForTicks / CROSSED_UP_TICKS, 0, 1)) * Moment.UNCROSSED.ticks());
    }
}
