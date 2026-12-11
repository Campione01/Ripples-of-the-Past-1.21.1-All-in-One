package rotp.addons.tusk.gametest;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.network.TuskFrozenLookPayload;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskTimeStopGameTests {
    private static int nextStopId = -7_730_000;

    private TuskTimeStopGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b3_t1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void poweredAct4MovesInAForeignTimeStop(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var powered = TuskAct4NailGameTests.act4(helper, "TuskTimeMoves");
            var ordinary = TuskAct4NailGameTests.act4(helper, "TuskTimeNoMove");
            var poweredStand = powered.stand();
            var ordinaryStand = ordinary.stand();
            ordinary.owner.setPos(ordinary.feet.add(-3, 0, 0));
            poweredStand.setPos(powered.feet.add(2, 0, 2));
            ordinaryStand.setPos(ordinary.feet.add(-2, 0, 2));
            var power = powered.power();
            power.setResolveLevel(power.getMaxResolveLevel() - 1);
            TimeStopState stop = beginForeignStop(helper, powered).state();
            helper.assertTrue(power.getResolveLevel() < power.getMaxResolveLevel()
                            && stop.shouldFreezePlayerView(powered.owner),
                    "Setup: unpowered ACT4 below maximum Resolve must start with the still frame");

            TuskSpinApi.reportGoldenSpin(powered.owner, true, 1.0F);
            helper.assertTrue(stop.shouldFreeze(ordinary.owner) && stop.shouldFreeze(ordinaryStand)
                            && !stop.shouldFreeze(poweredStand),
                    "A foreign time stop did not freeze the ordinary stand and exempt the powered stand");
            helper.assertFalse(stop.shouldFreezePlayerView(powered.owner),
                    "Activating Golden Spin must clear the still frame for ACT4 below maximum Resolve");

            Vec3 bodyStart = powered.owner.position();
            Motion initial = new Motion(powered.level.getGameTime(), poweredStand.position(), ordinaryStand.position());
            var samples = new ArrayList<Motion>();
            Consumer<ServerTickEvent.Post> observe = event -> {
                if (event.getServer() != powered.level.getServer()) {
                    return;
                }
                long tick = powered.level.getGameTime();
                if (tick > initial.tick() && tick <= initial.tick() + 12) {
                    samples.add(new Motion(tick, poweredStand.position(), ordinaryStand.position()));
                }
                TuskSpinApi.reportGoldenSpin(powered.owner, true, 1.0F);
            };
            NeoForge.EVENT_BUS.addListener(observe);
            TuskAct4NailGameTests.onFinish(helper, () -> NeoForge.EVENT_BUS.unregister(observe));

            helper.succeedWhen(() -> {
                helper.assertTrue(samples.size() == 12, "Waiting for all 12 server ticks under stopped time");
                Motion previous = initial;
                int movements = 0;
                for (Motion current : samples) {
                    helper.assertTrue(current.ordinary().distanceToSqr(initial.ordinary()) < 1.0E-10,
                            "Ordinary ACT4 moved in frozen time at game tick " + current.tick());
                    if (current.powered().distanceToSqr(previous.powered()) >= 1.0E-10) {
                        movements++;
                        helper.assertTrue(current.tick() % 6 == 0,
                                "Powered ACT4 moved on non-sixth game tick " + current.tick());
                    }
                    previous = current;
                }
                helper.assertTrue(movements > 0, "Powered ACT4 never moved across 12 stopped-time ticks");
                helper.assertTrue(powered.owner.position().distanceToSqr(bodyStart) < 1.0E-10,
                        "The powered stand user's body moved in foreign stopped time");
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_t2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void poweredUserCanUseTheNailShotInAForeignTimeStop(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskTimeShot");
            helper.assertTrue(canHoldNailShot(fixture), "Setup: ACT4 should admit the ordinary shot outside time stop");
            beginForeignStop(helper, fixture);
            helper.assertTrue(!canHoldNailShot(fixture), "Unpowered ACT4 could shoot in another player's time stop");

            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            helper.assertTrue(TimeStopState.shouldFreezeOnServer(fixture.owner),
                    "Golden Spin released the user's body from the foreign stop");
            helper.assertTrue(canHoldNailShot(fixture), "Powered ACT4 could not use nail shot in the foreign stop");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_t3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void frozenLookTurnsTheHeadWithinNinetyDegrees(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskTimeLook");
            beginForeignStop(helper, fixture);
            var user = fixture.owner;
            float initialYaw = user.getYRot();
            var look = new TuskFrozenLookPayload(initialYaw + 120.0F, 120.0F);
            var context = payloadContext(user);
            TuskFrozenLookPayload.handle(look, context);
            helper.assertTrue(user.getYRot() == initialYaw, "Unpowered ACT4 accepted the frozen look packet");
            TuskSpinApi.reportGoldenSpin(user, true, 1.0F);
            TuskFrozenLookPayload.handle(look, context);
            helper.assertTrue(Math.abs(Mth.wrapDegrees(user.getYRot() - initialYaw) - 90.0F) < 0.001F
                            && Math.abs(Mth.wrapDegrees(user.getYHeadRot() - initialYaw) - 90.0F) < 0.001F
                            && user.getXRot() == 90.0F,
                    "Frozen look did not apply the 90-degree yaw, head and pitch limits");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_d04_view", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4ViewFollowsResolveAndGoldenSpinInOneForeignStop(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var act3 = TuskNailGameTests.summon(helper, "TuskViewAct3", TuskAddon.ACT_3,
                    TuskAddon.TUSK.get().getMaxResolveLevel());
            var act4 = TuskAct4NailGameTests.act4(helper, "TuskViewAct4");
            act3.owner.setPos(act3.feet.add(-3, 0, 0));
            var owner = act4.owner;
            var stand = act4.stand();
            var power = act4.power();
            int maxResolve = power.getMaxResolveLevel();
            power.setResolveLevel(maxResolve - 1);
            helper.assertTrue(TuskAddon.isAct4User(owner) && power.getResolveLevel() == maxResolve - 1,
                    "Setup: the second player must have ACT4 one level below maximum Resolve");

            var foreignStop = beginForeignStop(helper, act4);
            var stop = foreignStop.state();
            helper.assertTrue(stop.isTimeStopped(act3.owner) && stop.shouldFreezePlayerView(act3.owner),
                    "Maximum Resolve must not release ACT3's still frame");
            helper.assertTrue(stop.shouldFreezePlayerView(owner) && stop.shouldFreeze(owner) && stop.shouldFreeze(stand),
                    "Unpowered ACT4 below maximum Resolve must receive the still frame with the player and Stand frozen");

            power.setResolveLevel(maxResolve);
            helper.assertTrue(!stop.shouldFreezePlayerView(owner) && stop.shouldFreeze(owner) && stop.shouldFreeze(stand),
                    "Maximum Resolve ACT4 must see while the player and Stand remain frozen");

            power.setResolveLevel(maxResolve - 1);
            TuskSpinApi.reportGoldenSpin(owner, true, 1.0F);
            var awareness = stop.canPlayerSeeAndMove(owner);
            helper.assertTrue(awareness.canSee() && !awareness.canMove()
                            && stop.shouldFreeze(owner) && !stop.shouldFreeze(stand),
                    "Below maximum Resolve, Golden Spin must retain legacy awareness and slow Stand movement");
            boolean viewFrozenWithGoldenSpin = stop.shouldFreezePlayerView(owner);

            TuskSpinApi.reportGoldenSpin(owner, false, 0.0F);
            helper.assertTrue(stop.getInstance(foreignStop.id()).filter(TimeStopState.Instance::isActive).isPresent()
                            && stop.isTimeStopped(owner),
                    "Setup: the same foreign time stop must still be active after Golden Spin ends");
            helper.assertTrue(stop.shouldFreezePlayerView(owner) && stop.shouldFreeze(owner) && stop.shouldFreeze(stand),
                    "ACT4 must return to the still frame and its Stand must refreeze when Golden Spin ends");
            helper.assertFalse(viewFrozenWithGoldenSpin,
                    "ACT4 must see with Golden Spin before the still frame returns in the same foreign stop");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_4b_dead_horse", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void deadHorseEndsGoldenSightDuringTheSameStop(GameTestHelper helper) {
        mountedStop(helper, "Tusk4bDeadHorse", (fixture, horse, stop) -> {
            horse.kill();
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            assertResistanceEnded(helper, fixture, stop, "killing the horse");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_4b_release", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void riderReleaseEndsGoldenSightBeforeAStaleReport(GameTestHelper helper) {
        mountedStop(helper, "Tusk4bRelease", (fixture, horse, stop) -> {
            fixture.owner.connection.handlePlayerInput(new ServerboundPlayerInputPacket(0.0F, 0.0F, false, false));
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            assertResistanceEnded(helper, fixture, stop, "releasing forward input");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_4b_stale_gallop", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void frozenHorseCannotKeepRenewingTheOldGallop(GameTestHelper helper) {
        mountedStop(helper, "Tusk4bStale", (fixture, horse, stop) -> {
            for (int tick = 1; tick <= 4; tick++) {
                final int elapsed = tick;
                helper.runAfterDelay(tick, () -> {
                    TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
                    if (elapsed == 4) {
                        helper.assertTrue(horse.isAlive() && fixture.owner.getVehicle() == horse,
                                "Setup: the rider must still be on the living, stopped horse");
                        assertResistanceEnded(helper, fixture, stop, "the horse ceasing to gallop");
                        helper.succeed();
                    }
                });
            }
        });
    }

    private static void mountedStop(GameTestHelper helper, String name, MountedStopCheck check) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, name);
            var horse = EntityType.HORSE.create(fixture.level);
            helper.assertTrue(horse != null, "Could not create the test horse");
            horse.setNoAi(true);
            horse.setNoGravity(true);
            horse.moveTo(fixture.feet.x, fixture.feet.y, fixture.feet.z);
            helper.assertTrue(fixture.level.addFreshEntity(horse), "Could not add the test horse");
            TuskAct4NailGameTests.onFinish(helper, horse::discard);
            helper.assertTrue(fixture.owner.startRiding(horse, true), "Could not mount the test horse");
            fixture.owner.connection.handlePlayerInput(new ServerboundPlayerInputPacket(0.0F, 1.0F, false, false));
            fixture.power().setResolveLevel(3);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            var stop = beginForeignStop(helper, fixture);
            helper.assertTrue(stop.state().shouldFreeze(horse) && !stop.state().shouldFreezePlayerView(fixture.owner),
                    "Setup: the stopped horse and ACT4 rider must start with Golden Spin sight");
            check.run(fixture, horse, stop);
        });
    }

    private static void assertResistanceEnded(GameTestHelper helper, TuskFixture fixture, ForeignStop stop, String cause) {
        helper.assertTrue(stop.state().getInstance(stop.id()).filter(TimeStopState.Instance::isActive).isPresent()
                        && stop.state().shouldFreeze(fixture.owner),
                "Setup: the same foreign stop must still be active and freezing the rider");
        helper.assertTrue(stop.state().shouldFreezePlayerView(fixture.owner) && stop.state().shouldFreeze(fixture.stand()),
                "Golden sight or movement survived " + cause);
    }

    @FunctionalInterface
    private interface MountedStopCheck {
        void run(TuskFixture fixture, Horse horse, ForeignStop stop);
    }


    private static boolean canHoldNailShot(TuskFixture fixture) {
        var checked = TuskNailGameTests.resolved(fixture, TuskAct4NailGameTests.NAIL_SHOT);
        return checked != null && AbilityInput.withConditionCheck(checked, fixture.owner, InputMethod.HOLD);
    }

    private static ForeignStop beginForeignStop(GameTestHelper helper, TuskFixture fixture) {
        var caster = new TuskFixture(helper, "TuskTimeCaster");
        caster.owner.setPos(caster.feet.add(0, 0, -4));
        var power = caster.power();
        var theWorld = ModStands.THE_WORLD.get();
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(theWorld)).status()
                        == StandPowerTransitions.Status.APPLIED,
                "Setup: the time-stop caster could not receive The World");
        power.setResolveLevel(4);
        power.getCurTypeData()._lockedAbilities.remove("time_stop");
        helper.assertTrue(power.getAbility("time_stop").isAbilityUnlocked(power),
                "Setup: the caster could not retain the test time stop");
        var state = fixture.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        int stopId = nextStopId--;
        var center = new ChunkPos(fixture.owner.blockPosition());
        TuskAct4NailGameTests.onFinish(helper, () -> state.removeInstance(stopId));
        helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(
                        stopId, 200, 200, center, 2, caster.owner.getId(), "tusk_test")),
                "Setup: could not start the other player's time stop");
        helper.assertTrue(state.shouldFreeze(fixture.owner), "Setup: the other player's time stop did not freeze ACT4's user");
        return new ForeignStop(state, stopId);
    }

    private static IPayloadContext payloadContext(ServerPlayer user) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("player")) {
                        return user;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private record ForeignStop(TimeStopState state, int id) {}

    private record Motion(long tick, Vec3 powered, Vec3 ordinary) {}
}
