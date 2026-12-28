package rotp.addons.anubis.client.fx;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.stand.StandHands;
import rotp.addons.anubis.strike.MoveView;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility.StandEntityChargedHeavy;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.impl.stands.silverchariot.SilverChariotBarrageAbility.SilverChariotBarrage;
import rotp.core.impl.stands.silverchariot.SilverChariotDashAttackAbility.DashStrike;
import rotp.core.impl.stands.silverchariot.SilverChariotSweepingAttackAbility.SweepingStrike;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandWeaponHands;

/** When a blade cuts: by the move its body is in the middle of, or by the arm that swings. Render thread only. */
public final class Strokes {
    /** So long after it began a stroke still leaves something behind it in the air. */
    private static final float CUTS_FOR_TICKS = 2.5F;
    private static final int BARRAGE_STROKE_TICKS = 4;

    /**
     * A Stand's blade is fastest just before it hits. In all their clips it comes down in this last part of the phase that ends with the
     * hit, and at least in its last tick; whatever goes before that only draws it back.
     */
    private static final float LIGHT_COMES_SHARE = 0.3F;
    private static final float HEAVY_COMES_SHARE = 0.17F;
    private static final float CHARGED_COMES_SHARE = 0.25F;
    /** Of Silver Chariot alone: in the phasing slash of everybody else the blade only moves with the hit. */
    private static final float CHARIOT_PHASING_COMES_SHARE = 0.2F;
    /** So old such a blow is when it hits. */
    private static final float HITS_AFTER_TICKS = 1;

    /** In the first part of its dash Silver Chariot only crosses its arms; then it cuts while it flies past. */
    private static final float CHARIOT_DASH_CROSSES_SHARE = 0.2F;
    /** In its flurry the blade is lifted first. From then on it comes down for a tick and goes up for a tick, in turn. */
    private static final int CHARIOT_BARRAGE_BEGINS_AFTER_TICKS = 3;
    private static final int CHARIOT_BARRAGE_CUT_TICKS = 1;

    private Strokes() {}

    /** How long ago the blade in this hand began to cut, or less than 0 when it does not. */
    public static float since(LivingEntity body, InteractionHand hand, float partialTick) {
        float ofMove = sinceInMove(body, hand, partialTick);
        if (ofMove >= 0) {
            return ofMove;
        }
        return body.swinging && body.swingingArm == hand ? Math.max(0, body.swingTime + partialTick) : -1;
    }

    /** Whether it cuts so hard now that it leaves something behind it. The mere swing of an arm does not. */
    public static boolean cuts(LivingEntity body, InteractionHand hand, float partialTick) {
        float since = sinceInMove(body, hand, partialTick);
        if (since >= 0 && body instanceof StandEntity stand && stand.getCurStandAction() instanceof SilverChariotBarrage) {
            return since % (2 * CHARIOT_BARRAGE_CUT_TICKS) < CHARIOT_BARRAGE_CUT_TICKS;
        }
        return since >= 0 && since < CUTS_FOR_TICKS;
    }

    private static float sinceInMove(LivingEntity body, InteractionHand hand, float partialTick) {
        MoveView move = MoveView.of(body, partialTick);
        if (move != null) {
            return move.hand() == hand ? since(body, move) : -1;
        }
        return body instanceof StandEntity stand && swings(stand, hand) ? sinceInBlow(stand.getCurStandAction(), partialTick) : -1;
    }

    /** For the game Silver Chariot's dash is a thrust of the rapier. To the eye both its blades cut in it, like scissors. */
    private static boolean swings(StandEntity stand, InteractionHand hand) {
        return StandHands.strikesWith(stand, hand) || stand.getCurStandAction() instanceof DashStrike;
    }

    private static float sinceInBlow(EntityActionInstance blow, float partialTick) {
        if (blow.isOver()) {
            return -1;
        }
        ActionPhase phase = blow.getPhase();
        float ticks = blow.getAnimPhaseTick(partialTick);
        if (blow instanceof StandEntityBarrage) {
            float cutting = blow instanceof SilverChariotBarrage ? ticks - CHARIOT_BARRAGE_BEGINS_AFTER_TICKS : ticks;
            return phase == ActionPhase.PERFORM && cutting >= 0 ? cutting % BARRAGE_STROKE_TICKS : -1;
        }
        ActionPhase hit = blow instanceof StandEntityChargedHeavy ? ActionPhase.RECOVERY : ActionPhase.PERFORM;
        float comesShare = comesShare(blow);
        if (phase.ordinal() < hit.ordinal()) {
            return phase.ordinal() == hit.ordinal() - 1 ? coming(comesShare, blow.getAnimPhaseLength() - ticks, blow.getAnimPhaseLength()) : -1;
        }
        float hitAt = blow.calcFullTicks(hit, 0);
        float sinceHit = blow.calcFullTicks(phase, ticks) - hitAt;
        if (blow instanceof DashStrike) {
            return sinceHit - CHARIOT_DASH_CROSSES_SHARE * (blow.calcFullTicks(ActionPhase.RECOVERY, 0) - hitAt);
        }
        return hitsAfterTicks(comesShare) + sinceHit;
    }

    /** 0 for every blow whose blade only moves with the hit. */
    private static float comesShare(EntityActionInstance blow) {
        return blow instanceof StandEntityChargedHeavy ? CHARGED_COMES_SHARE
                : blow instanceof StandEntityHeavyPunch || blow instanceof SweepingStrike ? HEAVY_COMES_SHARE
                : blow instanceof StandEntityPunch ? LIGHT_COMES_SHARE : 0;
    }

    private static float hitsAfterTicks(float comesShare) {
        return comesShare > 0 ? HITS_AFTER_TICKS : 0;
    }

    /** In the phase before the hit: from 0, as the blade begins to come down, to {@link #HITS_AFTER_TICKS}. Less than 0 before that. */
    private static float coming(float comesShare, float ticksToTheHit, float phaseTicks) {
        float comesForTicks = Math.max(HITS_AFTER_TICKS, comesShare * phaseTicks);
        return comesShare > 0 && ticksToTheHit <= comesForTicks ? HITS_AFTER_TICKS * (1 - ticksToTheHit / comesForTicks) : -1;
    }

    /** How long ago the blade began to cut in this very move of theirs, or less than 0 when it does not. */
    public static float since(LivingEntity body, MoveView move) {
        ActionPhase phase = move.phase();
        return switch (move.act()) {
            case SLASH -> sinceInStroke(move, 0);
            case PHASING -> sinceInStroke(move,
                    body instanceof StandEntity stand && StandWeaponHands.isSilverChariot(stand) ? CHARIOT_PHASING_COMES_SHARE : 0);
            case FLURRY -> phase == ActionPhase.PERFORM ? move.phaseTicks() % ClipTime.FLURRY_STROKE_TICKS : -1;
            // Its long part is the dash; the blade comes where that ends.
            case DRAW_SLASH -> phase == ActionPhase.RECOVERY ? move.phaseTicks() : -1;
            default -> -1;
        };
    }

    /** Of a move with one stroke, which hits in the one tick between winding up and coming back. */
    private static float sinceInStroke(MoveView move, float comesShare) {
        return switch (move.phase()) {
            case WINDUP -> coming(comesShare, move.phaseLengthTicks() - move.phaseTicks(), move.phaseLengthTicks());
            case PERFORM -> hitsAfterTicks(comesShare) + move.phaseTicks();
            case RECOVERY -> hitsAfterTicks(comesShare) + 1 + move.phaseTicks();
            default -> -1;
        };
    }
}
