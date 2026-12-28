package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.client.fx.Moment;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.strike.MoveView;
import rotp.addons.anubis.sword.AntiqueSwordState;
import rotp.core.powersystem.entityaction.ActionPhase;

/**
 * How far our own blade is out of its scabbard as one sees it. A stack only knows in or out; between the two the blade is on its way
 * for a moment, and when it does not want to, it stops there.
 */
enum Posture {
    SHEATHED(0),
    /** The guard one unit out of the mouth. */
    AJAR(0.15F),
    HALF(0.3F),
    BARE(0.5F),
    /** What is left with the holder while their Stand has the blade. */
    EMPTY_SCABBARD(1);

    private static final float DRAWN_AJAR_TICKS = 1.5F;
    private static final float DRAWN_HALF_TICKS = 3;
    private static final float GOES_HOME_AFTER_TICKS = 2.5F;
    private static final float AJAR_BEFORE_THE_CLICK_TICKS = 2;
    private static final float STUCK_AJAR_TICKS = 3;

    private final float property;

    Posture(float property) {
        this.property = property;
    }

    /** What the item's model calls it. */
    float property() {
        return property;
    }

    static Posture onStack(ItemStack stack) {
        return SwordStacks.isLent(stack) ? EMPTY_SCABBARD : AntiqueSwordState.of(stack).bare() ? BARE : SHEATHED;
    }

    /**
     * In the hand of somebody who has just done something with it.
     *
     * @param move of the hand that has the sword, or null
     */
    static Posture inHand(LivingEntity body, ItemStack stack, Mood mood, @Nullable MoveView move, float partialTick) {
        if (!isSeenOnItsWay(body, stack)) {
            return onStack(stack);
        }
        if (move != null && move.act() == HolderAct.DRAW_SLASH) {
            return ofDrawSlash(move);
        }
        if (mood.since(Moment.BROKEN, partialTick) >= 0) {
            return BARE;
        }
        float drawn = mood.since(Moment.DRAWN, partialTick);
        if (drawn >= 0) {
            return drawn < DRAWN_AJAR_TICKS ? AJAR : drawn < DRAWN_HALF_TICKS ? HALF : BARE;
        }
        float home = mood.since(Moment.SHEATHED, partialTick);
        if (home >= 0) {
            return goesHome(home, Moment.SHEATHED);
        }
        home = mood.since(Moment.SHEATHED_AGAINST_ITS_WILL, partialTick);
        if (home >= 0) {
            return goesHome(home, Moment.SHEATHED_AGAINST_ITS_WILL);
        }
        float stuck = mood.since(Moment.STUCK, partialTick);
        return stuck >= 0 && stuck < STUCK_AJAR_TICKS ? AJAR : onStack(stack);
    }

    /** How long the blade has been clear of its scabbard in the hand of somebody who has just drawn it, else less than 0. */
    static float outSince(LivingEntity body, ItemStack stack, Mood mood, @Nullable MoveView move, float partialTick) {
        if (!isSeenOnItsWay(body, stack)) {
            return -1;
        }
        if (move != null && move.act() == HolderAct.DRAW_SLASH) {
            return move.phase() == ActionPhase.RECOVERY ? move.phaseTicks() : -1;
        }
        return mood.since(Moment.DRAWN, partialTick) - DRAWN_HALF_TICKS;
    }

    /** How near its point is to the mouth of the scabbard on its way home, 0 to 1; 0 while nobody puts it away. */
    static float homeShare(LivingEntity body, ItemStack stack, Mood mood, float partialTick) {
        float home = Math.max(mood.since(Moment.SHEATHED, partialTick), mood.since(Moment.SHEATHED_AGAINST_ITS_WILL, partialTick));
        return isSeenOnItsWay(body, stack) ? Mth.clamp(home / GOES_HOME_AFTER_TICKS, 0, 1) : 0;
    }

    /**
     * Whether it can be somewhere between in and out. A creature has the blade out from its first moment with it, before its dash too, and
     * what is known of its ways is known only of the sword in which the spirit lives.
     */
    static boolean isSeenOnItsWay(LivingEntity body, ItemStack stack) {
        return OurModels.livesIn(stack) && !(body instanceof Mob);
    }

    private static Posture goesHome(float since, Moment how) {
        float untilClick = how.ticks() - Moment.AFTER_THE_CLICK_TICKS - since;
        return since < GOES_HOME_AFTER_TICKS ? BARE : untilClick > AJAR_BEFORE_THE_CLICK_TICKS ? HALF : untilClick > 0 ? AJAR : SHEATHED;
    }

    private static Posture ofDrawSlash(MoveView move) {
        if (move.phase() == ActionPhase.WINDUP) {
            return move.phaseTicks() < Moment.DRAW_SLASH_CLICK_SHARE * move.phaseLengthTicks() ? SHEATHED : AJAR;
        }
        return move.phase() == ActionPhase.PERFORM ? AJAR : BARE;
    }
}
