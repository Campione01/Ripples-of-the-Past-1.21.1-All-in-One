package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import net.minecraft.gametest.framework.GameTestTimeoutException;
import net.minecraft.gametest.framework.RetryOptions;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** {@link GameTestChunkMargin}: the chunks around a test cell are ready when the test starts. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GameTestChunkMarginGameTests {
	private GameTestChunkMarginGameTests() {}

	// a batch of its own: no other running test loads the chunks around this cell
	@GameTest(template = "empty", batch = "gametest_chunk_margin", timeoutTicks = 40)
	public static void actorsInTheChunksAroundTheCellAreFoundAndTicked(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos cell = helper.absolutePos(BlockPos.ZERO);
		ChunkPos cellChunk = new ChunkPos(cell);
		helper.assertTrue(GameTestChunkMargin.holdsMargin(helper.testInfo), "Expected this test to hold a margin");
		Map<ChunkPos, Pig> pigs = new LinkedHashMap<>();
		boolean scheduled = false;
		try {
			List<String> hidden = new ArrayList<>();
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					ChunkPos chunk = new ChunkPos(cellChunk.x + dx, cellChunk.z + dz);
					Pig pig = EntityType.PIG.create(level);
					helper.assertTrue(pig != null, "Could not create a pig");
					pig.setNoAi(true);
					pig.moveTo(chunk.getMiddleBlockX() + 0.5D, cell.getY() + 8.0D, chunk.getMiddleBlockZ() + 0.5D, 0.0F, 0.0F);
					helper.assertTrue(level.addFreshEntity(pig), "Could not add the pig of chunk " + chunk);
					pigs.put(chunk, pig);
					if (!level.getEntitiesOfClass(Pig.class, new AABB(pig.blockPosition())).contains(pig)) {
						hidden.add(relative(cellChunk, chunk));
					}
				}
			}
			helper.assertTrue(hidden.isEmpty(), "An entity added around the test cell is not found in the chunks " + hidden);
			scheduled = true;
			helper.runAfterDelay(5, () -> {
				try {
					List<String> frozen = new ArrayList<>();
					pigs.forEach((chunk, pig) -> {
						if (pig.tickCount < 4) {
							frozen.add(relative(cellChunk, chunk) + " ticks=" + pig.tickCount);
						}
					});
					helper.assertTrue(frozen.isEmpty(), "An entity around the test cell was not ticked for 5 ticks in the chunks "
							+ frozen);
				}
				finally {
					pigs.values().forEach(Pig::discard);
				}
				helper.succeed();
				helper.assertFalse(GameTestChunkMargin.holdsMargin(helper.testInfo), "Completed test retained its margin");
			});
		}
		finally {
			if (!scheduled) {
				pigs.values().forEach(Pig::discard);
			}
		}
	}

	// Its own batch keeps other tests from loading the neighbor.
	@GameTest(template = "empty", batch = "gametest_chunk_margin_optout", timeoutTicks = 40)
	@NoGameTestChunkMargin
	public static void optedOutTestKeepsVanillaChunkLoading(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos home = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
		ChunkPos neighbor = new ChunkPos(home.x + 1, home.z);
		helper.assertFalse(GameTestChunkMargin.holdsMargin(helper.testInfo), "An opted-out test acquired a margin");
		helper.succeedWhen(() -> {
			helper.assertTrue(level.isPositionEntityTicking(home.getWorldPosition()), "The template chunk must tick");
			helper.assertFalse(level.isPositionEntityTicking(neighbor.getWorldPosition()), "The opted-out neighbor is ticking");
		});
	}

	@GameTest(template = "empty", batch = "gametest_chunk_margin_lifecycle", timeoutTicks = 40)
	public static void nativeFailureTimeoutAndBatchAbortReleaseMargins(GameTestHelper helper) throws ReflectiveOperationException {
		ServerLevel level = helper.getLevel();
		GameTestInfo failed = probe(helper, "explicit_failure", 10, 0);
		GameTestInfo timedOut = probe(helper, "timeout", 0, -1);
		GameTestInfo aborted = probe(helper, "aborted", 10, 0);
		var tickerConstructor = GameTestTicker.class.getDeclaredConstructor();
		tickerConstructor.setAccessible(true);
		GameTestTicker ticker = tickerConstructor.newInstance();
		var batch = new GameTestBatch("margin_probe", List.of(aborted), ignored -> {}, ignored -> {});
		GameTestRunner.StructureSpawner useExisting = test -> Optional.of(test);
		GameTestRunner runner = new GameTestRunner(GameTestBatchFactory.fromGameTestInfo(), List.of(batch), level,
				ticker, useExisting, useExisting, false) {};
		try {
			GameTestChunkMargin.prepare(level, List.of(failed, timedOut));
			runner.start();
			helper.assertTrue(GameTestChunkMargin.holdsMargin(failed) && GameTestChunkMargin.holdsMargin(timedOut)
					&& GameTestChunkMargin.holdsMargin(aborted), "Each probe must own a margin");
			failed.fail(new IllegalStateException("Expected test failure"));
			timedOut.tick(runner);
			helper.assertTrue(timedOut.getError() instanceof GameTestTimeoutException, "The timeout probe did not time out");
			helper.assertFalse(GameTestChunkMargin.holdsMargin(failed), "Failed test retained its margin");
			helper.assertFalse(GameTestChunkMargin.holdsMargin(timedOut), "Timed-out test retained its margin");
			helper.assertTrue(GameTestChunkMargin.holdsMargin(aborted), "Completing one test released a peer's margin");
			ticker.clear();
			helper.assertFalse(GameTestChunkMargin.holdsMargin(aborted), "Aborted test retained its margin");
		}
		finally {
			GameTestChunkMargin.release(List.of(failed, timedOut, aborted));
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "gametest_chunk_margin_lifecycle", timeoutTicks = 40)
	public static void dedicatedServerDoesNotTouchItsChunkCache(GameTestHelper helper) throws ReflectiveOperationException {
		Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
		var singleton = unsafeClass.getDeclaredField("theUnsafe");
		singleton.setAccessible(true);
		Object unsafe = singleton.get(null);
		var allocate = unsafeClass.getMethod("allocateInstance", Class.class);
		ServerLevel ordinary = (ServerLevel) allocate.invoke(unsafe, ServerLevel.class);
		var server = ServerLevel.class.getDeclaredField("server");
		server.setAccessible(true);
		server.set(ordinary, allocate.invoke(unsafe, DedicatedServer.class));
		// With an active gate the uninitialized cache/level would fail during ticket preparation.
		GameTestChunkMargin.prepare(ordinary, List.of(probe(helper, "ordinary_server", 10, 0)));
		helper.succeed();
	}

	private static GameTestInfo probe(GameTestHelper helper, String name, int timeout, long setup) throws ReflectiveOperationException {
		GameTestInfo owner = helper.testInfo;
		var test = new TestFunction("margin_probe", name, owner.getStructureName(), timeout, setup, false, ignored -> {});
		GameTestInfo probe = new GameTestInfo(test, Rotation.NONE, helper.getLevel(), RetryOptions.noRetries());
		// Reuse the live cell without touching the running server's ticker or replacing the structure.
		var position = GameTestInfo.class.getDeclaredMethod("setStructureBlockPos", BlockPos.class);
		position.setAccessible(true);
		position.invoke(probe, owner.getStructureBlockPos());
		var placed = GameTestInfo.class.getDeclaredField("placedStructure");
		placed.setAccessible(true);
		placed.setBoolean(probe, true);
		probe.getStructureBlockEntity();
		probe.startExecution(0);
		return probe;
	}

	private static String relative(ChunkPos cellChunk, ChunkPos chunk) {
		return "(" + (chunk.x - cellChunk.x) + "," + (chunk.z - cellChunk.z) + ")";
	}
}
