package rotp.addons.tusk.gametest;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.addons.tusk.util.ExecutionDeathLock;
import rotp.core.JojoModConfig;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskExecutionTimeStopGameTests {
    private static final float FROZEN_DAMAGE = 0.5F;

    private TuskExecutionTimeStopGameTests() {}

    @GameTest(template = "empty", batch = "tusk_exec_stop_flight", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void launchedExecutionMovesAndHitsInAForeignStop(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecFlight");
            var stand = fixture.stand();
            var target = TuskExecutionGameTests.executionZombie(fixture, 250);
            var trace = new TuskExecutionGameTests.CombatTrace(helper, stand, target);
            onShot(helper, fixture, target, nail -> {
                ModConfigSpec.DoubleValue multiplier = JojoModConfig.COMMON_SPEC.getValues()
                        .get(List.of("Stand settings", "Time Stop", "timeStopDamageMultiplier"));
                double previous = multiplier.get();
                TuskAct4NailGameTests.onFinish(helper, () -> multiplier.set(previous));
                multiplier.set((double) FROZEN_DAMAGE);
                var stop = stopAfterLaunch(helper, fixture);
                helper.assertTrue(stop.shouldFreeze(target) && !stop.shouldFreeze(nail) && !stop.shouldFreeze(stand),
                        "The launched Execution must move while its victim and rider are frozen");
                helper.assertTrue(!stop.shouldFreezePlayerView(fixture.owner)
                                && !fixture.power().getAbility("tusk_nail_mode").checkConditions(fixture.power()).isPositive(),
                        "The rider must see the locked attack without gaining control");
                var riderStart = fixture.owner.position();
                var targetStart = target.position();
                var muzzle = nail.position();
                int flightAge = nail.tickCount;
                int rideAge = stand.getNailTicks();
                int standAge = stand.tickCount;
                int targetAge = target.tickCount;
                float health = target.getHealth();
                helper.runAfterDelay(2, () -> helper.assertTrue(stand.carriesNail(nail)
                                && nail.tickCount == flightAge + 2 && nail.position().distanceToSqr(muzzle) > 25
                                && stand.getNailTicks() == rideAge + 2,
                        "The Execution nail and ACT4 must both advance on each stopped flight tick"));
                helper.runAfterDelay(4, () -> helper.assertTrue(nail.isRemoved() && stand.executionHolds(target)
                                && ExecutionDeathLock.held(target) && stop.shouldFreeze(target)
                                && trace.nailHits.size() == 1 && target.getHealth() < health,
                        "The live nail did not hit and lock its frozen target ten blocks ahead"));
                // The mounted intro has ended by now. The combat alone must keep ACT4 moving.
                helper.runAfterDelay(30, () -> {
                    helper.assertTrue(!stand.isExecuting() && stand.getExecutionCombatStage() == ExecutionCombatTiming.BARRAGE
                                    && stand.tickCount == standAge + 30 && !stop.shouldFreeze(stand)
                                    && stand.executionHolds(target),
                            "Execution lost full speed between the nail impact and the barrage");
                    helper.assertTrue(stop.shouldFreeze(target) && target.tickCount == targetAge && target.position().equals(targetStart)
                                    && stop.shouldFreeze(fixture.owner) && fixture.owner.position().distanceToSqr(riderStart) < 1.0E-10,
                            "Execution released the rider or the victim from stopped time");
                    var hits = trace.barrageHits();
                    helper.assertTrue(hits.size() >= 2, "The frozen target did not take repeated barrage hits");
                    float damage = frozenHit(helper, target, trace.nailHits.getFirst(), 1.0F);
                    float perSwing = TuskExecutionGameTests.barrageDamage(stand) * TuskExecutionGameTests.damageMultiplier();
                    for (var hit : hits) {
                        int swings = ((DamageSourceModified) hit.source()).jojo_ripples$barrageHitsCount();
                        damage += frozenHit(helper, target, hit, perSwing * swings);
                    }
                    helper.assertTrue(Math.abs(health - target.getHealth() - damage) < 0.01F,
                            "Frozen health loss did not match the nail and barrage damage");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_exec_stop_reload", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void reloadedExecutionMovesBeforeItsFirstHomingTick(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecReload");
            var stand = fixture.stand();
            var target = TuskExecutionGameTests.executionZombie(fixture, 250);
            onShot(helper, fixture, target, nail -> {
                var saved = nail.saveWithoutId(new CompoundTag());
                nail.discard();
                var stop = stopAfterLaunch(helper, fixture);
                var restored = new NailEntity(TuskAddon.NAIL_ENTITY.get(), fixture.level);
                restored.load(saved);
                TuskAct4NailGameTests.onFinish(helper, restored::discard);
                helper.assertTrue(fixture.level.addFreshEntity(restored) && restored.tracks(target)
                                && restored.getOwner() == fixture.owner,
                        "Could not restore the Execution nail and its target");
                stand.attachNailCarrier(restored);
                helper.assertTrue(stand.executionLocked() && !stop.shouldFreeze(restored)
                                && !TuskTimeStop.slow(restored) && !TuskTimeStop.slow(stand),
                        "The restored Execution lost its lock before the first homing tick");
                int age = restored.tickCount;
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(restored.tickCount == age + 2 && restored.getHomingTargetId() == target.getId()
                                    && stand.carriesNail(restored) && stop.shouldFreeze(fixture.owner),
                            "Reloading the shot slowed its flight or released its rider");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_absolute_execution", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void absoluteStopHoldsLaunchedExecution(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskAbsExec");
            var stand = fixture.stand();
            var target = TuskExecutionGameTests.executionZombie(fixture, 250);
            onShot(helper, fixture, target, nail -> {
                // Put the live shot close enough to its recall deadline to cross it while held.
                nail.tickCount = nail.ticksLifespan() - 6;
                stand.attachNailCarrier(nail);
                var start = nail.position();
                int flightAge = nail.tickCount;
                int rideAge = stand.getNailTicks();
                var stop = TuskTimeStopGameTests.beginForeignStop(helper, fixture, true);
                var state = stop.state();
                helper.assertTrue(stand.executionLocked() && state.shouldFreeze(stand) && state.shouldFreeze(nail)
                                && !state.shouldFreezePlayerView(fixture.owner),
                        "The locked shot must stay visible while ACT4 and the nail are held");
                boolean moves = TuskTimeStop.moves(stand) || TuskTimeStop.moves(nail);
                helper.runAfterDelay(10, () -> {
                    helper.assertTrue(state.shouldFreeze(stand) && state.shouldFreeze(nail) && stand.carriesNail(nail)
                                    && nail.tickCount == flightAge && nail.position().equals(start)
                                    && stand.getNailTicks() == rideAge && !ExecutionDeathLock.held(target),
                            "The locked Execution advanced or expired during the absolute stop");
                    helper.assertFalse(moves, "Execution authorized particle movement through the absolute stop");
                    state.endAbsoluteStopForDepartingOwner(stop.caster());
                    helper.runAfterDelay(2, () -> {
                        helper.assertTrue(stand.carriesNail(nail) && nail.tickCount == flightAge + 2
                                        && stand.getNailTicks() == rideAge + 2 && nail.position().distanceToSqr(start) > 25,
                                "Execution did not resume at full speed after the absolute stop");
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_exec_stop_windup", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void foreignStopFreezesExecutionWindup(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecWindup");
            var stand = fixture.stand();
            var target = TuskExecutionGameTests.executionZombie(fixture, 250);
            TuskExecutionGameTests.startExecution(helper, fixture, target).thenExecute(() -> {
                float age = stand.getExecutionTicks(0);
                helper.assertTrue(stand.isExecutionCharging() && age > 0 && !TuskGoldenSpin.active(fixture.owner),
                        "The mounted Execution must have paid for the shot and still be winding up");
                var stop = TuskTimeStopGameTests.beginForeignStop(helper, fixture).state();
                helper.assertTrue(stop.shouldFreeze(stand), "Execution gave ACT4 movement before the nail was fired");
                helper.runAfterDelay(12, () -> {
                    helper.assertTrue(stop.shouldFreeze(stand) && stand.isExecutionCharging()
                                    && stand.getExecutionTicks(0) == age && stand.getNailEntityId() < 0,
                            "The stopped windup advanced or fired a nail");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_exec_stop_disabled", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void disabledResistanceFreezesLaunchedExecution(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecDisabled");
            var stand = fixture.stand();
            var target = TuskExecutionGameTests.executionZombie(fixture, 250);
            ModConfigSpec.BooleanValue resistance = TuskConfig.SPEC.getValues()
                    .get(List.of("act4", "timeStopResistanceEnabled"));
            boolean previous = resistance.get();
            TuskAct4NailGameTests.onFinish(helper, () -> resistance.set(previous));
            resistance.set(false);
            onShot(helper, fixture, target, nail -> {
                var stop = stopAfterLaunch(helper, fixture);
                helper.assertTrue(stop.shouldFreeze(stand) && stop.shouldFreeze(nail),
                        "Execution bypassed disabled time stop resistance");
                var muzzle = nail.position();
                int flightAge = nail.tickCount;
                int rideAge = stand.getNailTicks();
                helper.runAfterDelay(12, () -> {
                    helper.assertTrue(stop.shouldFreeze(stand) && stop.shouldFreeze(nail) && stand.carriesNail(nail)
                                    && nail.tickCount == flightAge && nail.position().distanceToSqr(muzzle) < 1.0E-10
                                    && stand.getNailTicks() == rideAge && !ExecutionDeathLock.held(target),
                            "The nail or ACT4 advanced with time stop resistance off");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_exec_stop_end", timeoutTicks = TuskFixture.TIMEOUT_TICKS + 70)
    public static void act4RefreezesAfterExecutionCombat(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecEnd");
            var stand = fixture.stand();
            var target = TuskExecutionGameTests.executionZombie(fixture, 1024);
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            TuskExecutionGameTests.startExecution(helper, fixture, target).thenWaitUntil(() ->
                    helper.assertTrue(stand.getExecutionCombatStage() == ExecutionCombatTiming.RETURN,
                            "Waiting for the final stage of the mounted Execution")).thenExecute(() -> {
                var stop = TuskTimeStopGameTests.beginForeignStop(helper, fixture).state();
                helper.assertTrue(!stop.shouldFreeze(stand) && !TuskGoldenSpin.active(fixture.owner),
                        "ACT4 froze before the last combat stage finished");
                int age = stand.tickCount;
                int remaining = ExecutionCombatTiming.length(ExecutionCombatTiming.RETURN) - stand.getNailTicks();
                helper.runAfterDelay(remaining, () -> helper.assertTrue(!stand.isExecutionCombat()
                                && !stand.isNailAssaultBusy() && stop.shouldFreeze(stand),
                        "ACT4 did not refreeze when Execution ended"));
                helper.runAfterDelay(remaining + 12, () -> {
                    helper.assertTrue(stand.isAlive() && stop.shouldFreeze(fixture.owner) && stop.shouldFreeze(stand)
                                    && stand.tickCount == age + remaining,
                            "Execution left ACT4 mobile in the same stop after combat");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_exec_stop_cancel", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void cancelledExecutionRefreezesWhileReturningFromNail(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecCancel");
            var stand = fixture.stand();
            var target = TuskExecutionGameTests.executionZombie(fixture, 250);
            onShot(helper, fixture, target, nail -> {
                var stop = stopAfterLaunch(helper, fixture);
                helper.runAfterDelay(2, () -> {
                    // Cancel before impact, while no combat task can start retraction on its own.
                    helper.assertTrue(stand.carriesNail(nail) && stand.executionLocked() && !stop.shouldFreeze(stand)
                                    && stand.getCurStandAction() == null && !stand.isBeingRetracted(),
                            "Expected a locked Execution still in flight");
                    stand.cancelNailAssault();
                    helper.assertTrue(nail.isRemoved() && !stand.isNailAssaultBusy() && !stand.executionLocked()
                                    && stand.isReturningFromNail() && stand.isBeingRetracted() && !stand.isCloseToUser(),
                            "Cancellation must leave ACT4 returning from the distant nail");
                    helper.assertTrue(stop.shouldFreeze(stand),
                            "Returning from a cancelled nail kept Execution's time-stop immunity");
                    helper.succeed();
                });
            });
        });
    }

    private static void onShot(GameTestHelper helper, TuskFixture fixture, Zombie target, Consumer<NailEntity> check) {
        var stand = fixture.stand();
        TuskExecutionGameTests.startExecution(helper, fixture, target).thenWaitUntil(() ->
                helper.assertTrue(fixture.level.getEntity(stand.getNailEntityId()) instanceof NailEntity,
                        "Waiting for the mounted Execution shot")).thenExecute(() -> {
            var nail = (NailEntity) fixture.level.getEntity(stand.getNailEntityId());
            TuskAct4NailGameTests.onFinish(helper, nail::discard);
            helper.assertTrue(nail.isExecutionNail() && nail.executionSpinEligible() && stand.carriesNail(nail)
                            && nail.getOwner() == fixture.owner && nail.tracks(target) && !TuskGoldenSpin.active(fixture.owner),
                    "The shot must carry ACT4 after spending Golden Spin");
            check.accept(nail);
        });
    }

    private static TimeStopState stopAfterLaunch(GameTestHelper helper, TuskFixture fixture) {
        var stop = TuskTimeStopGameTests.beginForeignStop(helper, fixture);
        // The usual caster position lies between the mounted shooter and the target.
        var caster = fixture.level.getEntity(stop.state().getInstance(stop.id()).orElseThrow().userId());
        caster.setPos(fixture.feet.add(6, 0, -4));
        stop.state().repinOrRelease(caster);
        return stop.state();
    }

    private static float frozenHit(GameTestHelper helper, Zombie target, TuskExecutionGameTests.Hit hit, float raw) {
        float armored = CombatRules.getDamageAfterAbsorb(target, raw, hit.source(), hit.armor(), hit.toughness());
        float expected = armored * FROZEN_DAMAGE;
        helper.assertTrue(expected > 0 && Math.abs(hit.damage() - expected) < 0.01F,
                "Frozen Execution damage was " + hit.damage() + ", expected " + expected);
        return hit.damage();
    }
}
