package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohPastMaterials;
import rotp.addons.twoh.overwrite.past.PastDeed.Act;
import rotp.addons.twoh.overwrite.past.PastDeed.Thing;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;

/**
 * The rewrites of what somebody picked up, lost or got in exchange. A part of the corpse goes its own ways, and what another
 * player has stays theirs.
 */
final class PastThingPlans {
    private PastThingPlans() {}

    static void plan(PastAsk ask, PastPlan plan) throws PastRefusal {
        Thing thing = (Thing) ask.entry().deed();
        Act act = switch (ask.option()) {
            case THING_BACK -> Act.TOOK;
            case THING_KEPT -> Act.LOST;
            case THING_UNDONE -> Act.BARTERED;
            default -> null;
        };
        if (thing.act() != act) throw new PastRefusal(Code.WRONG_TARGET);
        if (act != Act.LOST && ask.being() instanceof Player && !ask.own()) throw new PastRefusal(Why.THEIRS);
        if (Stream.concat(thing.stacks().stream(), thing.given().stream()).anyMatch(StandProof::protects)) {
            throw new PastRefusal(Why.CORPSE_PART);
        }
        switch (act) {
            case TOOK -> givenBack(ask, plan, thing);
            case LOST -> neverLost(ask, plan, thing);
            case BARTERED -> neverTraded(ask, plan, thing);
        }
        plan.says(ask, ask.fact());
    }

    private static double price(PastAsk ask) {
        return PastRules.current().prices().world().thingSouls() * PastPrice.weight(ask.writer(), ask.being()) * ask.ageFactor();
    }

    /** It lies at the feet of whoever had it before, or of the writer, or of the being itself when neither of them is near. */
    private static void givenBack(PastAsk ask, PastPlan plan, Thing took) throws PastRefusal {
        LivingEntity being = ask.being();
        List<ItemStack> held = took.stacks().stream().filter(stack -> PastPockets.count(being, stack, took.whole()) > 0).toList();
        if (held.isEmpty()) throw new PastRefusal(Why.OVER);
        double blocks = PastRules.current().reach().kinBlocks();
        LivingEntity had = ask.entry().other().map(who -> who.find(ask.writer().server)).orElse(null);
        LivingEntity to = Stream.of(had, ask.writer()).filter(Objects::nonNull)
                .filter(near -> near.level() == being.level() && near.closerThan(being, blocks)).findFirst().orElse(being);
        plan.costs(price(ask));
        for (ItemStack stack : held) plan.does(acts -> acts.handOver(being, stack, took.whole(), to));
    }

    /** What still lies somewhere comes at once, and the rest as it was then. */
    private static void neverLost(PastAsk ask, PastPlan plan, Thing lost) throws PastRefusal {
        if (!(ask.being() instanceof Player player)) throw new PastRefusal(Code.WRONG_TARGET);
        List<ItemEntity> lying = lying(ask, lost);
        var claims = new PastClaims();
        List<ItemStack> gone = new ArrayList<>();
        for (ItemStack stack : lost.stacks()) {
            int missing = claims.lying(lying, stack, stack.getCount(), lost.whole(),
                    (item, count) -> plan.does(acts -> acts.fetch(player, item, count)));
            if (missing > 0) gone.add(stack.copyWithCount(missing));
        }
        if (!gone.isEmpty() && !lost.whole()) throw new PastRefusal(Why.FORGOTTEN);
        ServerPlayer writer = ask.writer();
        double anew = gone.stream().mapToDouble(stack -> TwohPastMaterials.price(writer.server, stack)).sum();
        plan.costs(Math.max(price(ask), anew * ask.ageFactor()));
        for (ItemStack stack : gone) plan.does(acts -> acts.give(player, stack, Optional.empty()));
        // Nothing is ever taken out of another player's bag, so what came into it stays.
        if (!ask.own()) plan.staysForGood();
    }

    /** What came of it and still lies in some loaded place. */
    private static List<ItemEntity> lying(PastAsk ask, Thing thing) {
        return thing.loose().stream().map(id -> PastPockets.lying(ask.writer().server, id)).filter(Objects::nonNull).toList();
    }

    /** Both sides have what they had before. What a creature threw for it can lie there still, or be in the writer's bag. */
    private static void neverTraded(PastAsk ask, PastPlan plan, Thing trade) throws PastRefusal {
        ServerPlayer writer = ask.writer();
        List<ItemStack> goes = ask.own() ? trade.stacks() : trade.given();
        List<ItemStack> comes = ask.own() ? trade.given() : trade.stacks();
        List<PastPlan.Act> moves = new ArrayList<>();
        // What lies there goes last: when something else is refused, another mod may not let it lie there again.
        List<PastPlan.Act> last = new ArrayList<>();
        List<ItemEntity> lying = lying(ask, trade);
        var claims = new PastClaims();
        for (ItemStack stack : goes) {
            int missing = claims.lying(lying, stack, stack.getCount(), trade.whole(),
                    (item, count) -> last.add(acts -> acts.remove(ask.being(), item, count)));
            if (missing == 0) continue;
            if (PastPockets.count(writer, stack, trade.whole()) < missing) throw new PastRefusal(Why.OVER);
            ItemStack rest = stack.copyWithCount(missing);
            moves.add(acts -> acts.remove(writer, rest, trade.whole()));
        }
        for (ItemStack stack : comes) moves.add(acts -> acts.give(writer, stack, Optional.empty()));
        moves.addAll(last);
        plan.costs(price(ask)).does(acts -> acts.exchange(all -> {
            for (PastPlan.Act move : moves) move.write(all);
        }));
    }
}
