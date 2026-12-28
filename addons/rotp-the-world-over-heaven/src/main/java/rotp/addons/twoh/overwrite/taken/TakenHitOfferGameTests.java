package rotp.addons.twoh.overwrite.taken;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.overwrite.taken.TakenHitGameTests.Body;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.time.TwohTimeImmunity;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.timestop.TimeStopState;

/** How long a blow stands on offer, what a press fixes, what it costs, who is told, and when it is forgotten. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TakenHitOfferGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String BATCH = TakenHitGameTests.BATCH;

    private TakenHitOfferGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void takenOfferStandsAFewTicksLongerThanItShows(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var rules = TakenHitRules.current();
            var foe = victim.foe("First");
            float full = victim.getHealth();
            victim.hitBy(foe);
            victim.pass(rules.windowTicks() - 1);
            helper.assertValueEqual(victim.offered().ticksLeft(), 0, "Ticks shown at the end of the time");
            victim.pass(rules.graceTicks());
            helper.assertTrue(TakenHits.offer(victim).isPresent(), "The time that the server allows is too short");
            victim.pass(1);
            helper.assertTrue(TakenHits.offer(victim).isEmpty() && TakenHits.undo(victim).isEmpty() && victim.getHealth() < full,
                    "A blow came back after its time");
            victim.setHealth(full);
            victim.pass(1);
            victim.hitBy(foe);
            victim.pass(rules.windowTicks() + rules.graceTicks() - 1);
            TakenHits.undo(victim).orElseThrow();
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health at the last allowed tick");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenPressMeansTheBlowThatThePlayerSaw(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.body(100);
            victim.hitBy(victim.foe("First"));
            int seen = victim.offered().id();
            victim.hitBy(victim.foe("Second"));
            int newer = victim.offered().id();
            helper.assertTrue(newer != seen, "The newer blow is not on offer");
            victim.pass(TakenHitRules.current().graceTicks() - 1);
            helper.assertValueEqual(TakenHits.hold(victim, seen).orElseThrow().id(), seen, "Blow of a press that was on its way");
            TakenHits.release(victim);
            helper.assertValueEqual(victim.offered().id(), newer, "Blow on offer after the press was given up");
            victim.pass(2);
            helper.assertTrue(TakenHits.hold(victim, seen).isEmpty() && TakenHits.hold(victim, -1).isEmpty(), "A press for an old blow was taken");
            helper.assertValueEqual(TakenHits.hold(victim, newer).orElseThrow().id(), newer, "Blow of the press");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowOfAPressWaitsForItsWriteOrComesBack(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.body(100);
            var rules = TakenHitRules.current();
            var foe = victim.foe("First");
            float first = victim.hitBy(foe);
            victim.pass(rules.windowTicks() + rules.graceTicks() - 2);
            int id = victim.offered().id();
            TakenHits.hold(victim, id).orElseThrow();
            victim.pass(27);
            float later = victim.hitBy(foe);
            TakenHitGameTests.same(helper, victim.offered().taken(), first, "Points of the held blow after another of the same attacker");
            TakenHits.undo(victim).orElseThrow();
            TakenHitGameTests.same(helper, victim.getHealth(), 100 - later, "Health after the held blow");
            helper.assertTrue(victim.offered().id() != id, "The blow that came during the charge is not on offer");

            int next = victim.offered().id();
            TakenHits.hold(victim, next).orElseThrow();
            victim.pass(5);
            TakenHits.release(victim);
            helper.assertValueEqual(victim.offered().id(), next, "Blow given back by a press that was given up");
            TakenHits.hold(victim, next).orElseThrow();
            victim.pass(rules.windowTicks() + rules.graceTicks());
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "A forgotten press holds its blow for ever");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowCostsASoulForEveryPointThatComesBack(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.body(100);
            var foe = victim.foe("First");
            for (int hit = 0; hit < 4; hit++) victim.hitBy(foe);
            var whole = victim.offered();
            helper.assertTrue(whole.taken() == 20 && whole.back() == 20 && whole.price() == 20, "The whole blow: " + whole);
            victim.heal(10.5F);
            var rest = victim.offered();
            helper.assertTrue(rest.taken() == 20 && rest.back() == 9.5F && rest.price() == 10, "What did not heal: " + rest);
            victim.heal(8.5F);
            var scratch = victim.offered();
            helper.assertTrue(scratch.back() == 1 && scratch.price() == 2, "The least price: " + scratch);
            helper.assertValueEqual(TakenHits.undo(victim).orElseThrow().price(), 2L, "Price that is paid");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowCostsATenthInOnesOwnHeaven(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        TakenHitGameTests.scene(helper, victim -> {
            victim.body(100);
            var foe = victim.foe("First");
            for (int hit = 0; hit < 4; hit++) victim.hitBy(foe);
            helper.assertValueEqual(victim.offered().price(), 20L, "Price outside");
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(victim), 60) && TwohRealm.isInOwnRealm(victim),
                    "Setup: the way into the own Heaven");
            try {
                victim.hasChangedDimension();
                helper.assertValueEqual(victim.offered().price(), 2L, "Price in the own Heaven");
                var result = TakenHits.undo(victim).orElseThrow();
                helper.assertTrue(result.points() == 20 && result.price() == 2, "The write in the own Heaven: " + result);
            } finally {
                RealmService.back(victim);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowOfAnySizeComesBackWhole(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            victim.body(100);
            victim.pass(1);
            for (int hit = 0; hit < 6; hit++) victim.hitBy(foe);
            var view = victim.offered();
            helper.assertTrue(view.taken() == 30 && view.back() == 30 && view.price() == 30, "Points to come back: " + view);
            var result = TakenHits.undo(victim).orElseThrow();
            helper.assertTrue(result.points() == 30 && result.price() == 30, "Points that came back: " + result);
            TakenHitGameTests.same(helper, victim.getHealth(), 100, "Health after the write");
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "The rest of a blow is on offer again");
        });
    }

    @GameTest(template = "empty", batch = "twohTakenHitTimeStop")
    public static void takenTimeStandsStillWithItsVictim(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.body(100);
            var foe = victim.foe("First");
            var immunity = TwohTimeImmunity.setEnabled(() -> false);
            try (var stopper = new Body(helper, "HitTakenFoe", 0)) {
                stopper.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 100, 0, false, false, true));
                victim.hitBy(foe);
                var stop = GameTestTimeStops.hold(helper, victim.chunkPosition(), 1, 200);
                try {
                    helper.assertTrue(TimeStopState.shouldFreezeOnServer(victim) && !TimeStopState.shouldFreezeOnServer(stopper),
                            "The victim is not stopped");
                    victim.pass(1);
                    int left = victim.offered().ticksLeft();
                    victim.pass(40);
                    helper.assertTrue(victim.offered().paused() && victim.offered().ticksLeft() == left, "The time ran on: " + victim.offered());

                    float before = victim.getHealth();
                    for (int hit = 0; hit < 3; hit++) {
                        victim.invulnerableTime = 0;
                        stopper.fights(() -> victim.hurt(stopper.damageSources().playerAttack(stopper), 4));
                        victim.pass(30);
                    }
                    helper.assertTrue(victim.offered().hits() == 3, "The hits in stopped time are not one blow: " + victim.offered());
                    TakenHitGameTests.same(helper, victim.offered().taken(), before - victim.getHealth(), "Points in stopped time");
                } finally {
                    stop.release();
                }
                victim.pass(1);
                int left = victim.offered().ticksLeft();
                victim.pass(10);
                helper.assertTrue(!victim.offered().paused() && victim.offered().ticksLeft() == left - 10, "The time stands still for ever");
            } finally {
                TwohTimeImmunity.setEnabled(immunity);
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowIsForgottenWithDeathRewindAndLogout(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            var worn = new ItemStack(Items.IRON_CHESTPLATE);
            victim.setItemSlot(EquipmentSlot.CHEST, worn);
            var around = new AABB(victim.home, victim.home).inflate(2);
            long now = victim.level().getGameTime();
            victim.hitBy(foe);
            RewindAppliedEvent.post(null, victim.serverLevel(), now, around, TakenHitGameTests.TEST, Set.of(victim.getUUID()));
            helper.assertTrue(TakenHits.offer(victim).isPresent(), "A rewind that left the victim out took the blow away");
            RewindAppliedEvent.post(null, victim.serverLevel(), now, around, TakenHitGameTests.TEST);
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "A blow outlived the rewind of its victim");

            victim.hitBy(foe);
            helper.assertTrue(PieceMark.of(worn) != 0, "The worn piece has no number");
            victim.server.getPlayerList().remove(victim);
            helper.assertTrue(TakenHits.of(victim) == null && PieceMark.of(worn) == 0, "The blow of a player who left is kept");
        });
        TakenHitGameTests.scene(helper, victim -> {
            victim.hitBy(victim.foe("First"));
            victim.invulnerableTime = 0;
            victim.hurt(victim.damageSources().generic(), 10_000);
            helper.assertTrue(victim.isDeadOrDying(), "The victim is not dead");
            helper.assertTrue(TakenHits.offer(victim).isEmpty() && TakenHits.undo(victim).isEmpty(), "A deadly blow is on offer");
            victim.pass(1);
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "A deadly blow is on offer a tick later");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowDoesNotFollowIntoANewBody(GameTestHelper helper) {
        for (boolean dead : new boolean[] {false, true}) {
            try (var victim = new Body(helper, "HitTaken", 0)) {
                victim.stand(TheWorldOverHeavenAddon.TWOH.get());
                var worn = new ItemStack(Items.IRON_CHESTPLATE);
                victim.setItemSlot(EquipmentSlot.CHEST, worn);
                victim.hitBy(victim.foe("First"));
                helper.assertTrue(TakenHits.offer(victim).isPresent() && PieceMark.of(worn) != 0, "No blow before the new body, dead " + dead);
                if (dead) {
                    victim.invulnerableTime = 0;
                    victim.hurt(victim.damageSources().generic(), 10_000);
                }
                victim.told();
                var players = victim.server.getPlayerList();
                var next = players.respawn(victim, !dead, dead ? Entity.RemovalReason.KILLED : Entity.RemovalReason.CHANGED_DIMENSION);
                try {
                    helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(next) && TakenHits.offer(next).isEmpty() && PieceMark.of(worn) == 0,
                            "The blow followed into a new body, dead " + dead);
                    TakenHits.of(next).tickEnd();
                    var told = victim.told();
                    helper.assertTrue(told.size() == 1 && told.getFirst().hit().isEmpty(), "Told in the new body, dead " + dead + ": " + told);
                } finally {
                    players.remove(next);
                    next.discard();
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowOutlivesAJourneyAndIsToldAgain(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            float full = victim.getHealth();
            victim.hitBy(victim.foe("First"));
            var view = victim.offered();
            victim.told();
            victim.travel(victim.server.getLevel(Level.NETHER), new Vec3(0.5, 96, 0.5));
            victim.pass(1);
            var told = victim.told();
            helper.assertTrue(told.size() == 1 && told.getFirst().hit().orElseThrow().id() == view.id(), "Told after the journey: " + told);
            var result = TakenHits.undo(victim).orElseThrow();
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health in another dimension");
            helper.assertTrue(!result.placeLeft() && victim.level().dimension() == Level.NETHER, "A journey of the victim's own was taken back");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenOfferIsToldOnlyWhenItChanges(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.pass(5);
            helper.assertTrue(victim.told().isEmpty(), "Told of no blow");
            victim.hitBy(victim.foe("First"));
            var told = victim.told();
            helper.assertTrue(told.size() == 1 && told.getFirst().hit().equals(TakenHits.offer(victim)), "Told of the blow: " + told);
            victim.pass(60);
            helper.assertTrue(victim.told().isEmpty(), "Told again although only time passed");
            victim.heal(1);
            victim.pass(20);
            told = victim.told();
            helper.assertTrue(told.size() == 1 && told.getFirst().hit().orElseThrow().ticksLeft() == TakenHitRules.current().windowTicks() - 62,
                    "Told after healing: " + told);
            victim.pass(TakenHitRules.current().windowTicks());
            told = victim.told();
            helper.assertTrue(told.size() == 1 && told.getFirst().hit().isEmpty(), "Told at the end of the time: " + told);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenOfferReachesTheClientWhole(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.hitBy(victim.foe("First"));
            for (var sent : new TakenHitPayload[] {new TakenHitPayload(TakenHits.offer(victim)), new TakenHitPayload(Optional.empty())}) {
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), victim.registryAccess(), ConnectionType.NEOFORGE);
                TakenHitPayload.STREAM_CODEC.encode(buffer, sent);
                helper.assertTrue(sent.equals(TakenHitPayload.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(), "Changed on its way: " + sent);
                buffer.release();
            }
            var view = victim.offered();
            new TakenHitPayload(Optional.of(view)).receive(1000);
            var shown = TakenHitPayload.shown();
            helper.assertTrue(shown.ticksLeft(1000) == view.ticksLeft() && shown.ticksLeft(1010) == view.ticksLeft() - 10
                    && shown.ticksLeft(5000) == 0, "Time that the client counts down");
            TakenHitPayload.forget();
            helper.assertTrue(TakenHitPayload.shown() == null, "The client keeps the offer of another server");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitsCostAnIdleTickNothing(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            int ticks = 20_000;
            victim.pass(ticks);
            long start = System.nanoTime();
            victim.pass(ticks);
            long each = (System.nanoTime() - start) / ticks;
            victim.hitBy(victim.foe("First"));
            start = System.nanoTime();
            victim.pass(100);
            LOGGER.info("A holder without a blow costs {} ns a tick, with one {} ns", each, (System.nanoTime() - start) / 100);
            helper.assertTrue(each < 50_000, "A holder without a blow costs " + each + " ns a tick");
        });
    }

    @GameTest(template = "empty", batch = "twohTakenHitServer", timeoutTicks = 60)
    public static void takenHitsAreFollowedByTheServersOwnTicks(GameTestHelper helper) {
        var victim = new Body(helper, "HitTaken", 0);
        victim.stand(TheWorldOverHeavenAddon.TWOH.get());
        helper.testInfo.addListener(victim);
        var foe = victim.foe("First");
        helper.runAfterDelay(2, () -> {
            victim.invulnerableTime = 0;
            helper.assertTrue(foe.doHurtTarget(victim), "The blow did not land");
        });
        helper.runAfterDelay(22, () -> {
            helper.assertValueEqual(victim.offered().ticksLeft(), TakenHitRules.current().windowTicks() - 20, "Ticks left after twenty ticks");
            TakenHits.undo(victim).orElseThrow();
            TakenHitGameTests.same(helper, victim.getHealth(), victim.getMaxHealth(), "Health after the write");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohTakenHitEnd")
    public static void takenHitsEndWithTheServerAndAWorldRewind(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            var foe = victim.foe("First");
            victim.hitBy(foe);
            TakenHits.onWorldRewind(new WorldRewindEvent.Post(victim.server, null, RewindRequest.EVERYTHING.leaving(victim.getUUID()), null));
            helper.assertTrue(TakenHits.offer(victim).isPresent(), "The rewind left him alone, but the blow he took is gone");
            victim.pass(1);
            victim.told();
            TakenHits.onWorldRewind(new WorldRewindEvent.Post(victim.server, null, RewindRequest.EVERYTHING, null));
            victim.pass(1);
            var told = victim.told();
            helper.assertTrue(TakenHits.offer(victim).isEmpty() && told.size() == 1 && told.getFirst().hit().isEmpty(),
                    "A blow outlived the rewind of the world: " + told);
            victim.hitBy(foe);
            TakenHits.onStop(null);
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "A blow outlived the server");
        });
    }
}
