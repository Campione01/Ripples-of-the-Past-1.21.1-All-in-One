package rotp.addons.anubis.stand;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.stand.StandMeleeReachQuery;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.init.SimpleTagKey;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_useitem.StandItemUse;
import rotp.core.util.functions.MathUtil;
import rotp.core.util.functions.UtilFunctions;

/**
 * Which Stands can hold the sword, in which of their hands, how near their user they have to be, and which cut as a holder does. Changes
 * nothing.
 */
public final class StandHands {
    // Lists for packs and add-ons: data/rotp_anubis/ripples_tags/stands/.
    /** Have no hand for a sword, although their moves are those of a body with hands. */
    private static final SimpleTagKey<StandType> CANNOT_HOLD = stands("cannot_hold");
    /** Fight in a way of their own and know what to do with a sword all the same. */
    private static final SimpleTagKey<StandType> ALSO_HOLDS = stands("also_holds");
    /** Their right hand is not for holding things. */
    private static final SimpleTagKey<StandType> HOLDS_LEFT = stands("holds_left");
    /** Have no cut of their own, so they make the strokes a holder makes. What they do without the sword stays on the variation key. */
    private static final SimpleTagKey<StandType> CUTS_LIKE_A_HOLDER = stands("cuts_like_a_holder");
    /** The same, but beside their user they keep to their own ways. */
    private static final SimpleTagKey<StandType> CUTS_WHEN_STEERED = stands("cuts_when_steered");
    /** A Stand that has been left standing leaves the sword behind from here on: the rest of it is in the user's hand. */
    private static final double LEASH_BLOCKS = 10;

    private StandHands() {}

    private static SimpleTagKey<StandType> stands(String name) {
        return SimpleTagKey.create(StandType.class, AnubisAddon.id(name));
    }

    /** Whether somebody with this power has a Stand that could hold the sword, out or not. Null has none. Both sides. */
    public static boolean canHold(@Nullable StandPower power) {
        StandType type = power == null ? null : power.getPowerType();
        return type != null && !CANNOT_HOLD.contains(type) && (ALSO_HOLDS.contains(type)
                || power.getCurTypeData() != null && power.getCurTypeData().getAllSkills().containsKey(StandItemUse.SKILL));
    }

    /** Whether this Stand of theirs could hold it as it is now: one that turns into another body may have hands only in some. Both sides. */
    public static boolean canHold(StandPower power, StandEntity stand) {
        MeleeReachProfile own = stand.getMeleeReachProfile();
        return stand.canHoldItems() && canHold(power) && (own == null || own.group().isMelee());
    }

    /** The whole Stand of this being, called and in the same world with them; null for none, and for mere arms that come for one blow. */
    @Nullable
    static StandEntity beside(LivingEntity user) {
        StandPower power = StandPower.get(user);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        return stand != null && stand.isAlive() && !stand.isArmsOnlyMode() && stand.level() == user.level() ? stand : null;
    }

    /** Whether things can pass between their hands. */
    static boolean isWithinReach(StandEntity stand, LivingEntity user) {
        return StandItemInput.distanceCondition(stand, user).isPositive();
    }

    /**
     * Whether one that can leave its user for good stands too far from them with it, told to stay there. One that is steered goes as far
     * as it can, and one on its way back brings it along.
     */
    static boolean hasStrayed(StandEntity stand, LivingEntity user) {
        return !stand.isManuallyControlled() && !stand.followingUserIsEnabled() && !StandMeleeReachQuery.group(stand).usesStandRange()
                && MathUtil.getAABBDistance(stand.getBoundingBox(), user.getBoundingBox()) > LEASH_BLOCKS;
    }

    /**
     * Whether it would make a holder's strokes with the sword now: slashes and flurries. Says nothing of whether it has the sword. Both
     * sides.
     */
    public static boolean cutsLikeAHolder(StandEntity stand) {
        ResourceLocation type = stand.getStandType();
        return (CUTS_LIKE_A_HOLDER.contains(type) || CUTS_WHEN_STEERED.contains(type) && stand.isManuallyControlled())
                && hasItsHands(stand);
    }

    /** Hierophant Green in somebody's body and Red Hot Chili Pepper in a wire, unseen there, have none; nor has one that has lost its arms. */
    private static boolean hasItsHands(StandEntity stand) {
        StandPower power = stand.getUserPower();
        return !LivingComponentPossession.isPossessingSomeone(stand) && !stand.underInvisibilityEffect()
                && (power == null || power.getStandInstance().map(own -> own.hasPart(StandPart.ARMS)).orElse(true));
    }

    /**
     * The hand of it that would take the sword, or null when none is free.
     *
     * @param alreadyIn the hand in which the sword itself lies: it comes first and counts as empty. Null for none
     */
    @Nullable
    static InteractionHand handFor(StandEntity stand, @Nullable InteractionHand alreadyIn) {
        boolean leftOnly = HOLDS_LEFT.contains(stand.getStandType());
        for (InteractionHand hand : alreadyIn == InteractionHand.OFF_HAND
                ? List.of(InteractionHand.OFF_HAND, InteractionHand.MAIN_HAND)
                : List.of(InteractionHand.MAIN_HAND, InteractionHand.OFF_HAND)) {
            boolean free = hand == alreadyIn || stand.getItemInHand(hand).isEmpty();
            if (free && !StandHeldItemLocks.isLocked(stand, hand)
                    && !(leftOnly && UtilFunctions.getHandSide(stand, hand) == HumanoidArm.RIGHT)) {
                return hand;
            }
        }
        return null;
    }

    /** Whether the blow this Stand strikes now is one of that hand, and not of its other one or of a foot. A barrage is one of both. */
    public static boolean strikesWith(StandEntity stand, InteractionHand hand) {
        EntityActionInstance blow = stand.getCurStandAction();
        return blow != null && (blow.getStrikingHand() == hand || blow instanceof StandEntityBarrage barrage && barrage.strikesInTurn());
    }
}
