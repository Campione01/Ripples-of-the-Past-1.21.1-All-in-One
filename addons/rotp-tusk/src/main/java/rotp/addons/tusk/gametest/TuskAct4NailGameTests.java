package rotp.addons.tusk.gametest;

import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.ability.Act1PointShot;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskAct4NailGameTests {
    private static final short INPUT_KEY = 93;
    static final String NAIL_SHOT = "tusk_nail_shot";

    private TuskAct4NailGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b3_a1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4PointShotUsesItsSlot(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4Point");
            fire(helper, fixture, 1, false, nail -> {
                var state = TuskAddon.state(fixture.owner);
                int cooldown = TuskConfig.cooldown(TuskAddon.ACT_4);
                helper.assertTrue(nail.getAct() == TuskAddon.ACT_4 && nail.isPointShot() && !nail.isInfiniteNail(),
                        "An ACT4 tap must fire one ordinary ACT4 point nail");
                helper.assertTrue(state.getNailCooldown(0) == cooldown && state.getNailCooldownLength(0) == cooldown
                                && state.getNailCount() == 9,
                        "The point shot did not spend one slot for the ACT4 cooldown of " + cooldown);
                for (int slot = 1; slot < 10; slot++) {
                    helper.assertTrue(state.isNailReady(slot), "Point shot spent another nail slot " + slot);
                }
                helper.succeed();
            });
        });
    }

    // The owner, 2026-12-31: while ACT4 is steered its user's body stands level and still, and ACT4 looks by its player alone.
    @GameTest(template = "empty", batch = "tusk_b3_steered", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aSteeredAct4ShootsWhereItLooksAndTheBodyStandsStill(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4Steered");
            var stand = fixture.stand();
            var user = fixture.owner;
            StandEntityManualControlToggle.on(fixture.level, stand);
            helper.assertTrue(stand.isManuallyControlled(), "Setup: ACT4 was not taken over");
            // west and down at the ground, four blocks above the user, who looks south
            stand.absMoveTo(fixture.feet.x, fixture.feet.y + 4.0, fixture.feet.z, 90.0F, 45.0F);
            stand.setYHeadRot(90.0F);
            fire(helper, fixture, 1, false, nail -> {
                Vec3 way = nail.getDeltaMovement().normalize();
                Vec3 toAim = Act1PointShot.aimPoint(user).subtract(nail.position()).normalize();
                helper.assertTrue(way.x < -0.3 && way.dot(toAim) > 0.99,
                        "ACT4 looks west and down, its user's nail flies " + way + " and not " + toAim);
                for (int tick = 0; tick < 5; tick++) {
                    fixture.tickPlayer();
                }
                helper.assertTrue(Math.abs(user.getYRot()) < 0.01F && Math.abs(user.getXRot()) < 0.01F
                                && Math.abs(user.getYHeadRot()) < 0.01F && Math.abs(user.yBodyRot) < 0.01F,
                        "The shot turned the user's body: yaw " + user.getYRot() + ", pitch " + user.getXRot() + ", head "
                                + user.getYHeadRot() + ", body " + user.yBodyRot);
                helper.succeed();
            });
        });
    }

    // The open ground is far behind the zombie, so a nail for the ground would pass wide of it.
    @GameTest(template = "empty", batch = "tusk_b3_steered", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void theNailOfASteeredAct4sUserFliesToTheBeingItLooksAt(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4Sees");
            var stand = fixture.stand();
            StandEntityManualControlToggle.on(fixture.level, stand);
            stand.absMoveTo(fixture.feet.x, fixture.feet.y + 4.0, fixture.feet.z, 90.0F, 0.0F);
            stand.setYHeadRot(90.0F);
            var target = fixture.spawnStillZombie(stand.getEyePosition().add(-3.0, -1.0, 0.0));
            fire(helper, fixture, 1, false, nail -> {
                Vec3 way = nail.getDeltaMovement().normalize();
                helper.assertTrue(target.getBoundingBox().clip(nail.position(), nail.position().add(way.scale(12.0))).isPresent(),
                        "ACT4 looks at the zombie at " + target.position() + ", its user's nail flies " + way + " from "
                                + nail.position());
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_a2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void perfectGoldenSpinShotCarriesTheStand(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4Rides");
            var stand = fixture.stand();
            fire(helper, fixture, 35, true, nail -> {
                helper.assertTrue(nail.isInfiniteNail() && stand.getNailPhase() == 2 && stand.carriesNail(nail),
                        "A full Golden Spin shot did not put ACT4 in phase 2 on its infinite nail");
                assertGoldenView(helper, fixture, 400, false);
                helper.assertTrue(nail.carrierGolden() && stand.hasGoldenAssault(),
                        "Spending the gauge stripped the shot or its rider of Golden Spin");
                helper.assertTrue(TuskAddon.state(fixture.owner).isStandInNail(),
                        "The user state did not report ACT4 riding the nail");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_a3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void withoutTheGoldenSpinTheChargedShotIsOrdinary(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4Plain");
            fire(helper, fixture, 35, 0.5F, nail -> {
                assertGoldenView(helper, fixture, 400, false);
                helper.assertTrue(nail.isGolden() && !nail.isInfiniteNail() && !nail.carrierGolden()
                                && nail.getHomingTargetId() == -1,
                        "A half gauge must fire an ordinary full-charge nail without homing");
                helper.assertTrue(fixture.stand().getNailPhase() == 0 && !TuskAddon.state(fixture.owner).isStandInNail(),
                        "An ordinary charged shot put ACT4 into its nail ride");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_a4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void perfectGoldenSpinNailHomesOnItsTarget(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4Homing");
            Vec3 from = backOfRange(fixture);
            var target = fixture.spawnStillZombie(from.add(6, 0, 20));
            float health = target.getHealth();
            onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            fire(helper, fixture, 35, true, nail -> {
                helper.assertTrue(nail.isInfiniteNail() && nail.getHomingTargetId() == target.getId(),
                        "The Golden Spin nail did not select the off-axis zombie");
                long deadline = helper.getTick() + 60;
                helper.succeedWhen(() -> {
                    helper.assertTrue(helper.getTick() <= deadline, "The homing nail did not hit within 60 ticks");
                    helper.assertTrue(target.getHealth() < health, "The homing nail has not reached the off-axis zombie");
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_a5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void homingNailGivesUpWhenItsTargetDies(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4NoTarget");
            var target = fixture.spawnStillZombie(backOfRange(fixture).add(6, 0, 20));
            fire(helper, fixture, 35, true, nail -> {
                helper.assertTrue(nail.getHomingTargetId() == target.getId(), "Setup: the nail did not acquire the zombie");
                Vec3[] straight = new Vec3[1];
                Vec3[] previous = new Vec3[1];
                helper.runAfterDelay(1, () -> {
                    helper.assertTrue(target.isAlive() && !nail.isRemoved() && nail.getDeltaMovement().lengthSqr() > 0,
                            "Setup: the live nail must be in flight before its target dies");
                    target.kill();
                    straight[0] = nail.getDeltaMovement().normalize();
                    previous[0] = nail.position();
                });
                for (int tick = 1; tick <= 5; tick++) {
                    int elapsed = tick;
                    helper.runAfterDelay(1 + tick, () -> {
                        helper.assertTrue(!nail.isRemoved() && nail.getHomingTargetId() == -1,
                                "The live nail did not give up its dead target on tick " + elapsed);
                        helper.assertTrue(nail.getDeltaMovement().normalize().distanceToSqr(straight[0]) < 1.0E-8
                                        && nail.position().subtract(previous[0]).dot(straight[0]) > 0,
                                "The nail did not continue straight on tick " + elapsed);
                        previous[0] = nail.position();
                        if (elapsed == 5) {
                            helper.succeed();
                        }
                    });
                }
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_a6", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void goldenSpinViewFollowsTheReport(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = act4(helper, "TuskAct4SpinView");
            TuskSpinApi.reportGoldenSpin(fixture.owner, false, 0.5F);
            assertGoldenView(helper, fixture, 400, false);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 0.1F);
            assertGoldenView(helper, fixture, 80, false);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            assertGoldenView(helper, fixture, 800, true);
            helper.runAfterDelay(3, () -> {
                fixture.tickPlayer();
                assertGoldenView(helper, fixture, 0, false);
                helper.succeed();
            });
        });
    }

    private static void assertGoldenView(GameTestHelper helper, TuskFixture fixture, int amount, boolean active) {
        var user = fixture.owner;
        var state = TuskAddon.state(user);
        var sync = state.toSyncNBT();
        helper.assertTrue(TuskGoldenSpin.amount(user) == amount && TuskGoldenSpin.active(user) == active,
                "Golden Spin view did not report amount " + amount + " / active " + active);
        helper.assertTrue(state.getCavalrySpin() == amount && state.isInfiniteSpinning() == active
                        && sync.getInt("CavalrySpin") == amount && sync.getBoolean("InfiniteSpinning") == active,
                "The Tusk state and sync keys did not match the Golden Spin view");
    }

    private static Vec3 backOfRange(TuskFixture fixture) {
        // Both shooter and target stay in the fixture's entity-ticking margin, 20 blocks apart.
        Vec3 at = fixture.feet.add(0, 0, -9);
        fixture.owner.setPos(at);
        return at;
    }

    static TuskFixture act4(GameTestHelper helper, String name) {
        return TuskNailGameTests.summon(helper, name, TuskAddon.ACT_4, 3);
    }

    static void fire(GameTestHelper helper, TuskFixture fixture, int ticks, boolean golden,
                     Consumer<NailEntity> afterRelease) {
        fire(helper, fixture, ticks, golden ? 1.0F : 0.0F, afterRelease);
    }

    static void fire(GameTestHelper helper, TuskFixture fixture, int ticks, float gauge,
                             Consumer<NailEntity> afterRelease) {
        TuskSpinApi.reportGoldenSpin(fixture.owner, gauge == 1.0F, gauge);
        var checked = TuskNailGameTests.resolved(fixture, NAIL_SHOT);
        helper.assertTrue(checked != null && AbilityInput.withConditionCheck(checked, fixture.owner, InputMethod.HOLD),
                "The ACT4 nail shot refused normal HOLD input");
        var input = new FriendlyByteBuf(Unpooled.buffer());
        try {
            AbilityInput.keyPress(INPUT_KEY, checked.ability, fixture.owner, input, InputMethod.HOLD, 0.0F,
                    BufferingState.clickCanBuffer(), fixture.power().getAbility(NAIL_SHOT).abilityId);
        } finally {
            input.release();
        }
        var action = AbilityInput.getHeldAction(fixture.owner, PowerClass.STAND);
        helper.assertTrue(action != null && action.ability == checked.ability, "The ACT4 nail shot did not start");
        helper.startSequence().thenWaitUntil(() -> {
            TuskSpinApi.reportGoldenSpin(fixture.owner, gauge == 1.0F, gauge);
            helper.assertTrue(AbilityInput.getHeldAction(fixture.owner, PowerClass.STAND) == action,
                    "The ACT4 nail shot stopped before release");
            float actual = action.getPhaseTick();
            if (actual > ticks) {
                throw new IllegalStateException("ACT4 held-action clock skipped " + ticks + ", observed " + actual);
            }
            helper.assertTrue(actual == ticks, "Waiting for " + ticks + " live held ticks, observed " + actual);
        }).thenExecute(() -> {
            TuskSpinApi.reportGoldenSpin(fixture.owner, gauge == 1.0F, gauge);
            AbilityInput.keyRelease(INPUT_KEY, fixture.owner);
            var nails = fixture.level.getEntities(TuskAddon.NAIL_ENTITY.get(), nail -> nail.getOwner() == fixture.owner);
            onFinish(helper, () -> nails.forEach(NailEntity::discard));
            helper.assertTrue(nails.size() == 1, "Expected one ACT4 nail after release, got " + nails.size());
            afterRelease.accept(nails.getFirst());
        });
    }

    static void onFinish(GameTestHelper helper, Runnable cleanup) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override
            public void testStructureLoaded(GameTestInfo test) {}

            @Override
            public void testPassed(GameTestInfo test, GameTestRunner runner) {
                cleanup.run();
            }

            @Override
            public void testFailed(GameTestInfo test, GameTestRunner runner) {
                cleanup.run();
            }

            @Override
            public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
                cleanup.run();
            }
        });
    }
}
