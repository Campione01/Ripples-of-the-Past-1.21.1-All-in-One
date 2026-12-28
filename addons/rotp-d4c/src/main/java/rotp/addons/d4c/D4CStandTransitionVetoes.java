package rotp.addons.d4c;

import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.MutationOperation;
import rotp.core.api.stand.StandPowerTransitions.MutationQuery;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandPowerTransitions.TransitionQuery;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;

/**
 * Whose Stand nobody else takes or changes: Love Train's user, its vessel, and whoever has the whole corpse, whose own will
 * is free.
 */
public final class D4CStandTransitionVetoes {
    public static final ResourceLocation OWNER =
            D4CAddon.id("love_train_transition_veto");

    private static final String MAID_IN_HEAVEN_MOD = "rotp_maid_in_heaven";

    private D4CStandTransitionVetoes() {}

    public static void register() {
        StandPowerTransitions.registerVeto(
                OWNER,
                D4CStandTransitionVetoes::vetoes);
        StandPowerTransitions.registerMutationVeto(
                OWNER,
                D4CStandTransitionVetoes::vetoesMutation);
    }

    static final String MSG_STAND_PROTECTED =
            "message.rotp_d4c.stand_protected_by_love_train";
    static final String MSG_STAND_CHANGE_PROTECTED =
            "message.rotp_d4c.stand_change_protected_by_love_train";

    static boolean vetoes(TransitionQuery query) {
        boolean vesselRemoval = isVesselInitiated(query.target(), query.context())
                && D4CLoveTrainManga.vesselStand().equals(query.current().getStandId());
        if (!isProtected(query.target()) && !vesselRemoval) {
            return wouldTakeFromWholeCorpse(query.target(), query.context());
        }
        boolean vetoed = switch (query.operation()) {
            case CLEAR, EXTRACT, FULL_RESET -> true;
        };
        // 1.16 StandPowerMixin putOutStand/clear notice (action bar only)
        if (vetoed) {
            D4CPhase2BService.notify(query.target(), MSG_STAND_PROTECTED);
        }
        return vetoed;
    }

    static boolean vetoesMutation(MutationQuery query) {
        if (!isProtected(query.target()) && !vetoesVesselReplacement(query)) {
            return query.operation() == MutationOperation.REPLACE
                    && wouldTakeFromWholeCorpse(query.target(), query.context());
        }
        boolean vetoed = switch (query.operation()) {
            case INSERT, REPLACE -> true;
        };
        // 1.16 StandPowerMixin giveStandFromInstance notice
        if (vetoed) {
            D4CPhase2BService.notify(
                    query.target(), MSG_STAND_CHANGE_PROTECTED);
        }
        return vetoed;
    }

    private static boolean vetoesVesselReplacement(MutationQuery query) {
        ResourceLocation vesselStand = D4CLoveTrainManga.vesselStand();
        return query.operation() == MutationOperation.REPLACE
                && isVesselInitiated(query.target(), query.context())
                && query.current().filter(current -> vesselStand.equals(current.getStandId())).isPresent()
                && !vesselStand.equals(query.replacement().getStandId());
    }

    private static boolean isVesselInitiated(LivingEntity target, TransitionContext context) {
        Entity actor = context.actor();
        if (target == null || actor == null || !target.isAlive() || !D4CLoveTrainVessel.isCarrying(target)) {
            return false;
        }
        if (MAID_IN_HEAVEN_MOD.equals(context.source().getNamespace())) {
            // MiH also uses the maid as actor for automatic slot cleanup.
            return target instanceof OwnableEntity owned && actor.getUUID().equals(owned.getOwnerUUID());
        }
        return actor == target;
    }

    // Whitesnake names nobody as the one who takes a Stand; the ability that is running does.
    private static boolean wouldTakeFromWholeCorpse(LivingEntity target, TransitionContext context) {
        return SaintCorpseHolders.keepsStandFrom(target, StandPowerTransitions.takerOf(context));
    }

    private static boolean isProtected(LivingEntity target) {
        return target != null && target.hasEffect(D4CAddon.LOVE_TRAIN);
    }
}
