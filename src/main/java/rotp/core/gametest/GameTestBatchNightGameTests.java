package rotp.core.gametest;

import java.util.List;
import java.util.Optional;

import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestBatch;
import net.minecraft.gametest.framework.GameTestBatchFactory;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.GameTestTicker;
import net.minecraft.gametest.framework.RetryOptions;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Every GameTest batch starts at midnight with the daylight cycle off (GameTestRunnerMixin), so a test that needs the sun
 * sets it up itself and a test of the sun's absence is not decided by the batches before it.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GameTestBatchNightGameTests {
	private static final long MIDNIGHT = 18000L;

	private GameTestBatchNightGameTests() {}

	// a batch of its own: no other test in it has moved the clock before this one starts
	@GameTest(template = "empty", batch = "gametest_batch_night", timeoutTicks = 40)
	public static void everyBatchStartsAtNightWithTheClockStopped(GameTestHelper helper) throws ReflectiveOperationException {
		ServerLevel level = helper.getLevel();
		GameRules.BooleanValue daylight = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
		helper.assertTrue(level.getDayTime() % 24000L == MIDNIGHT && !level.isDay() && !daylight.get(),
				"This batch started at " + level.getDayTime() % 24000L + " (day " + level.isDay() + ", daylight cycle " + daylight.get()
						+ "), not at midnight with the clock stopped");
		long time = level.getDayTime();
		GameTestInfo probe = probe(helper);
		var tickerConstructor = GameTestTicker.class.getDeclaredConstructor();
		tickerConstructor.setAccessible(true);
		GameTestTicker ticker = tickerConstructor.newInstance();
		GameTestRunner.StructureSpawner useExisting = test -> Optional.of(test);
		GameTestRunner runner = new GameTestRunner(GameTestBatchFactory.fromGameTestInfo(),
				List.of(new GameTestBatch("night_probe", List.of(probe), ignored -> {}, ignored -> {})), level, ticker, useExisting, useExisting,
				false) {};
		try {
			// the batch before left the sun up and the clock running
			daylight.set(true, level.getServer());
			level.setDayTime(6000L);
			level.updateSkyBrightness();
			helper.assertTrue(level.isDay(), "The probe could not leave the day behind");
			runner.start();
			helper.assertTrue(level.getDayTime() % 24000L == MIDNIGHT && !level.isDay() && !daylight.get(),
					"A batch started after a day at " + level.getDayTime() % 24000L + " (day " + level.isDay() + ", daylight cycle "
							+ daylight.get() + ")");
		}
		finally {
			ticker.clear();
			GameTestChunkMargin.release(List.of(probe));
			daylight.set(false, level.getServer());
			level.setDayTime(time);
			level.updateSkyBrightness();
		}
		helper.succeed();
	}

	// a test of this cell's batch that the probe runner starts and never runs: it reuses the live cell and its structure
	private static GameTestInfo probe(GameTestHelper helper) throws ReflectiveOperationException {
		GameTestInfo owner = helper.testInfo;
		var test = new TestFunction("night_probe", "night_probe", owner.getStructureName(), 10, 0, false, ignored -> {});
		GameTestInfo probe = new GameTestInfo(test, Rotation.NONE, helper.getLevel(), RetryOptions.noRetries());
		var position = GameTestInfo.class.getDeclaredMethod("setStructureBlockPos", BlockPos.class);
		position.setAccessible(true);
		position.invoke(probe, owner.getStructureBlockPos());
		var placed = GameTestInfo.class.getDeclaredField("placedStructure");
		placed.setAccessible(true);
		placed.setBoolean(probe, true);
		probe.getStructureBlockEntity();
		return probe;
	}
}
