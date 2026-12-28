package rotp.addons.twoh.overwrite.past;

import rotp.addons.twoh.overwrite.past.PastOption.Write;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;

/** Finds out what a rewrite would do, and whether all of it can be done, without changing anything. */
final class PastPlans {
    private PastPlans() {}

    static PastPlan of(PastAsk ask) throws PastRefusal {
        PastOption option = ask.option();
        if (option.write() == Write.ELSEWHERE) throw new PastRefusal(Code.WRONG_TARGET);
        PastOption standing = ask.standingOption();
        if (option == standing && saysTheSame(ask)) throw new PastRefusal(Code.ALREADY_EXISTS);
        if (ask.entry() != null && standing != null && standing.isLastWord()) throw new PastRefusal(Why.NO_LONGER_HOLDS);
        PastPlan plan = new PastPlan(ask);
        switch (option.kind()) {
            case GRUDGE, CHASE -> PastHunts.plan(ask, plan);
            case WOUND -> PastFightPlans.wound(ask, plan);
            case HEALING -> PastFightPlans.healing(ask, plan);
            case EFFECT -> PastFightPlans.effect(ask, plan);
            case KILL -> PastFightPlans.kill(ask, plan);
            case OWNER, TAMED -> PastTiePlans.owner(ask, plan);
            case NAME -> PastTiePlans.name(ask, plan);
            case RIDING -> PastTiePlans.riding(ask, plan);
            case VILLAGER -> PastVillagePlans.plan(ask, plan);
            case ORIGIN -> PastOriginPlans.plan(ask, plan);
            case CONVERSION -> PastShapePlans.conversion(ask, plan);
            case AGE -> PastShapePlans.age(ask, plan);
            case CARE -> PastCarePlans.plan(ask, plan);
            case THING -> PastThingPlans.plan(ask, plan);
            case MOVE -> PastPlacePlans.move(ask, plan);
            case FALL -> PastPlacePlans.fall(ask, plan);
            case BLAST -> PastGroundPlans.blast(ask, plan);
            case BLOCKS -> PastGroundPlans.blocks(ask, plan);
            case REWRITTEN -> PastStops.neverHeld(ask, plan);
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
        return plan;
    }

    /** Of what the game itself shows, the plan compares the present: it may have changed since it was written. */
    private static boolean saysTheSame(PastAsk ask) {
        if (ask.option().turnsGrudge()) {
            if (!PastHunts.holdsStill(ask)) return false;
        } else if (ask.entry() == null) {
            return false;
        }
        return switch (ask.option().asks()) {
            case NOTHING -> true;
            case YOU, WHO, PLAYER -> ask.standing().now().who().filter(who -> who.id().equals(ask.who().getUUID())).isPresent();
            default -> false;
        };
    }
}
