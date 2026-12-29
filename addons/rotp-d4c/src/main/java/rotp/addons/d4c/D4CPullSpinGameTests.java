package rotp.addons.d4c;

import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.travel.D4CDimensionTravelService;
import rotp.core.api.stand.WorldEffects;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CPullSpinGameTests {
    private D4CPullSpinGameTests() {}

    @GameTest(template = "empty", batch = "d4c_spin_pull", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 20)
    public static void aPulledBodyAndItsReturnKeepTheNextPulse(GameTestHelper h) {
        D4CInfiniteSpinGameTests.withWorlds(h, true, journey -> {
            var owner = journey.user();
            Vec3 feet = owner.position();
            var victim = EntityType.HUSK.create(journey.end());
            victim.setNoAi(true);
            victim.moveTo(feet);
            owner.moveTo(feet.add(0, 0, -2));
            h.assertTrue(journey.end().addFreshEntity(victim), "No victim in the End");
            UUID id = victim.getUUID();
            try {
                var hit = D4CInfiniteSpinGameTests.hit(h, journey.caster(), victim);
                var before = D4CInfiniteSpinGameTests.pulse(h, victim, hit);
                victim.tickCount += 9;
                victim.moveTo(feet);
                victim.setDeltaMovement(Vec3.ZERO);
                h.assertTrue(D4CDimensionTravelService.safeArrival(journey.parallel(), victim) != null, "No landing");
                h.assertTrue(D4CDimensionTravelService.placePulledPortal(owner, victim), "No pull portal");
                D4CInfiniteSpinGameTests.cross(victim);
                LivingEntity away = arrival(h, victim, journey.parallel());
                before.check(h, away);
                var next = D4CInfiniteSpinGameTests.pulse(h, away, before);
                away.tickCount += 9;
                var trip = WorldEffects.list(journey.end()).stream().filter(entry -> entry.owner() == owner
                        && entry.type() == WorldEffects.Type.PARALLEL_WORLD).findFirst().orElseThrow();
                h.assertTrue(trip.cancel(owner), "Could not send the victim home");
                LivingEntity back = arrival(h, away, journey.end());
                next.check(h, back);
                D4CInfiniteSpinGameTests.pulse(h, back, next);
            } finally {
                for (ServerLevel level : new ServerLevel[] {journey.end(), journey.parallel()}) {
                    if (level.getEntity(id) instanceof LivingEntity body) {
                        D4CInfiniteSpinGameTests.clear(body);
                        body.discard();
                    }
                }
            }
        });
    }

    private static LivingEntity arrival(GameTestHelper h, LivingEntity from, ServerLevel destination) {
        h.assertTrue(from.isRemoved(), "The victim did not depart from " + from.level().dimension().location());
        var into = (LivingEntity) destination.getEntity(from.getUUID());
        h.assertTrue(into != null, "The victim did not reach " + destination.dimension().location());
        // The record follows the UUID. Only the local effect distinguishes the discarded body.
        h.assertTrue(!D4CInfiniteSpinGameTests.hasEffect(from), "The discarded body kept its own effect");
        h.assertTrue(into.tickCount == from.tickCount, "Travel put off the next pulse");
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(into));
        return into;
    }
}
