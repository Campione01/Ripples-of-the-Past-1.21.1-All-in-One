package rotp.addons.twoh.overwrite.past;

import java.util.Optional;

import net.minecraft.world.entity.npc.AbstractVillager;
import rotp.addons.twoh.overwrite.past.PastDeed.Traded;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrite of the trade that a villager once took up. */
final class PastVillagePlans {
    private PastVillagePlans() {}

    static void plan(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (ask.option() != PastOption.TRADE_FORGOTTEN || !(ask.being() instanceof AbstractVillager trader)
                || ask.entry() != null && !(ask.entry().deed() instanceof Traded)) {
            throw new PastRefusal(Code.WRONG_TARGET);
        }
        if (trader.isTrading()) throw new PastRefusal(Why.BUSY);
        PastTrade present = PastTrade.of(trader);
        Optional<PastFact> craft = PastPresent.trade(trader);
        if (craft.isEmpty()) throw new PastRefusal(Why.OVER);
        plan.costs(PastRules.current().prices().ties().tradeSouls()).does(acts -> acts.set(trader, PastFacets.TRADE, present.before()))
                .says(ask, ask.fact(), ask.entry() == null ? craft : Optional.empty())
                .undoes(line -> line.deed() instanceof Traded && line != ask.entry());
    }
}
