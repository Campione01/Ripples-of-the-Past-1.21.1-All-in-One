package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.past.PastDeed.Stopped;
import rotp.addons.twoh.overwrite.past.PastFightPlans.Loss;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Who stood still in stopped time, and what they lost meanwhile. A creature that lost nothing has nothing to tell of it; a
 * player and a marked being have.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
final class PastStops {
    private static final Map<Stop, List<Held>> HELD = new HashMap<>();

    private record Stop(ServerLevel level, int id) {}

    private record Held(LivingEntity being, float health, float golden, long since) {}

    private PastStops() {}

    static void forget() {
        HELD.clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void begins(TimeStopLifecycleEvent.Added event) {
        if (!PastWatch.isOn()) return;
        ServerLevel level = event.getLevel();
        var held = new ArrayList<Held>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity being && event.getInstance().covers(being.chunkPosition())
                    && TimeStopState.shouldFreezeOnServer(being) && PastWatch.watches(being)) {
                held.add(new Held(being, being.getHealth(), being.getAbsorptionAmount(), PastWatch.now(being)));
            }
        }
        if (!held.isEmpty()) HELD.put(new Stop(level, event.getInstance().id()), held);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void ends(TimeStopLifecycleEvent.Removed event) {
        List<Held> held = HELD.remove(new Stop(event.getLevel(), event.getInstance().id()));
        if (held == null) return;
        Optional<PastBeing> by = event.getLevel().getEntity(event.getInstance().userId()) instanceof LivingEntity user
                ? Optional.of(PastBeing.of(user)) : Optional.empty();
        for (Held one : held) {
            LivingEntity being = one.being();
            if (being.isRemoved() || !being.isAlive() || !PastWatch.watches(being)) continue;
            var stopped = new Stopped(Math.max(0, one.health() - being.getHealth()), Math.max(0, one.golden() - being.getAbsorptionAmount()));
            if (stopped.health() > 0 || stopped.golden() > 0 || being instanceof Player || OverwriteMarks.hasPositionHistoryMark(being)) {
                PastLogs.add(being, new PastEntry(0, one.since(), PastWatch.now(being), by, stopped, Optional.empty()));
            }
        }
    }

    /** Whoever was never held did not lose what they lost while they were, and the wounds of that time are none. */
    static void neverHeld(PastAsk ask, PastPlan plan) throws PastRefusal {
        Stopped stopped = (Stopped) ask.entry().deed();
        double health = stopped.health();
        double golden = stopped.golden();
        for (PastRewrite rewrite : ask.log().rewrites()) {
            PastEntry line = ask.log().entry(rewrite.subject().key());
            if (line == null || !isWithin(ask.entry(), line) || rewrite.settled()) continue;
            for (PastBack.Health back : rewrite.moved()) {
                if (!back.being().equals(ask.being().getUUID())) continue;
                health -= back.health();
                golden -= back.golden();
            }
        }
        Loss loss = PastFightPlans.giveBack(ask, plan, Math.max(0, health), Math.max(0, golden));
        if (!loss.any()) throw new PastRefusal(Why.OVER);
        PastFightPlans.endFlight(ask, plan);
        plan.costs(PastFightPlans.price(ask, loss)).undoes(line -> isWithin(ask.entry(), line)).says(ask, ask.fact());
    }

    /** Whether this line is a loss of health from beginning to end within that time. */
    private static boolean isWithin(PastEntry stop, PastEntry line) {
        boolean loss = switch (line.kind()) {
            case WOUND, FALL, BLAST -> true;
            default -> false;
        };
        return loss && line.from() >= stop.from() && line.until() <= stop.until();
    }
}
