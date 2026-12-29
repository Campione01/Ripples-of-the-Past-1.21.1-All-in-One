package rotp.addons.madeinheaven.state;

import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.state.MadeInHeavenUniverseGameTests.Scene;
import rotp.core.powersystem.standpower.StandPower;

/** Whose the date is: the acceleration's while it runs and its owner has Made in Heaven, nobody's from then on. */
@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class AcceleratedDateGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;

    private AcceleratedDateGameTests() {}

    // Rule G3 (RS-T3 rows T3-22 to T3-24): during the acceleration the day time belongs to Made in Heaven.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihDayTime", timeoutTicks = 40)
    public static void aRewindDoesNotSetTheAcceleratedDayTimeBack(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-date-owner");
            TimeAccelerationState state = MadeInHeavenAddon.accelerationState(scene.level);
            state.begin(owner.getUUID(), TimeAccelerationMode.WORLD_ACCELERATES);
            long owned = scene.level.getDayTime() + 6000L;
            scene.level.setDayTime(owned);
            state.ownDayTime(owned);
            scene.level.setDayTime(owned - 120L);
            TimeAccelerationService.reassertDayTime(scene.server);
            helper.assertTrue(scene.level.getDayTime() == owned,
                    "A rewind's setback is undone: expected " + owned + ", got " + scene.level.getDayTime());
            scene.level.setDayTime(owned + 24000L);
            TimeAccelerationService.reassertDayTime(scene.server);
            helper.assertTrue(scene.level.getDayTime() == owned + 24000L,
                    "A forward change (a night slept through) goes along, got " + scene.level.getDayTime());
            TimeAccelerationService.clear(scene.level, TimeAccelerationService.ClearReason.MANUAL);
            scene.level.setDayTime(owned - 120L);
            TimeAccelerationService.reassertDayTime(scene.server);
            helper.assertTrue(scene.level.getDayTime() == owned - 120L,
                    "Without the acceleration the day time is nobody's");
        }
        helper.succeed();
    }

    // A pack run of 2026-12-29: the Stand taken away and the time set by two commands between the same two ticks.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihDateStandLost", timeoutTicks = 120)
    public static void aTimeSetRightAfterTheStandIsTakenAwayStays(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer owner;
        long[] reached = new long[1];
        try {
            owner = scene.madeInHeaven("mih-date-lost");
            scene.level.setDayTime(21_000L);
            helper.assertTrue(TimeAccelerationService.startByFate(owner, TimeAccelerationMode.WORLD_ACCELERATES),
                    "Setup: the climb begins");
        }
        catch (RuntimeException | Error failure) {
            scene.close();
            throw failure;
        }
        helper.runAfterDelay(40, () -> scene.server.tell(new TickTask(scene.server.getTickCount(), () -> {
            reached[0] = scene.level.getDayTime();
            command(scene, owner, "jojo_ripples stand remove");
            command(scene, owner, "gamerule doDaylightCycle false");
            command(scene, owner, "time set 4200");
        })));
        helper.runAfterDelay(50, () -> {
            try {
                StandPower power = StandPower.get(owner);
                helper.assertTrue(reached[0] > 21_040L && (power == null || !power.hasPower()),
                        "Setup: the climb had run ahead to " + reached[0] + " and the Stand is gone");
                helper.assertTrue(scene.level.getDayTime() == 4_200L
                                && !MadeInHeavenAddon.accelerationState(scene.level).hasSession(),
                        "The time set after the Stand was taken away stays: " + scene.level.getDayTime()
                                + ", session " + MadeInHeavenAddon.accelerationState(scene.level).hasSession());
            }
            finally {
                scene.close();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihDateCatchUp", timeoutTicks = 40)
    public static void aCatchUpLetsGoOfTheDateWithItsOwnersStand(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-date-catch-up");
            scene.runToCatchUp(owner, 240_000L, Set.of());
            for (int tick = 0; tick < 100; tick++) {
                UniverseResetService.tick(scene.server);
            }
            long reached = scene.level.getDayTime();
            scene.level.setDayTime(reached - 60L);
            TimeAccelerationService.reassertDayTime(scene.server);
            helper.assertTrue(reached > 60L && scene.level.getDayTime() == reached && scene.data.catchUpRunning(),
                    "While its owner has the Stand the catch-up keeps its date: expected " + reached + ", got "
                            + scene.level.getDayTime());
            command(scene, owner, "jojo_ripples stand remove");
            scene.level.setDayTime(reached - 60L);
            TimeAccelerationService.reassertDayTime(scene.server);
            helper.assertTrue(scene.level.getDayTime() == reached - 60L,
                    "Without the Stand the date is nobody's: expected " + (reached - 60L) + ", got "
                            + scene.level.getDayTime());
            helper.assertTrue(!scene.data.catchUpRunning() && scene.data.stage() == UniverseStage.CATCH_UP
                            && !MadeInHeavenAddon.accelerationState(scene.level).hasSession(),
                    "The catch-up has stopped and its universe stays incomplete");
        }
        helper.succeed();
    }

    private static void command(Scene scene, ServerPlayer owner, String command) {
        scene.server.getCommands().performPrefixedCommand(
                scene.server.createCommandSourceStack().withEntity(owner).withSuppressedOutput(), command);
    }
}
