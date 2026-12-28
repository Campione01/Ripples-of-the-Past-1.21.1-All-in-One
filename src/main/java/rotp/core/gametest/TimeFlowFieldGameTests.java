package rotp.core.gametest;

import java.util.UUID;
import java.util.function.Predicate;

import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeFlowFields.Field;
import rotp.core.api.time.TimeFlowFields.Scope;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.LevelTickRateState;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.ticks.LevelChunkTicks;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowFieldGameTests {
	private static final String BATCH = "time_flow_fields";

	private TimeFlowFieldGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowScopeOverlapAndEntityExemptions(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos center = new ChunkPos(-2, 3);
		Scope area = Scope.area(level.dimension(), center, 1);
		var exempt = EntityType.COW.create(level);
		var affected = EntityType.COW.create(level);
		helper.assertTrue(exempt != null && affected != null, "Could not create test entities");
		exempt.setPos(-31, 80, 49);
		affected.setPos(-31, 80, 49);
		var server = level.getServer();
		UUID fast = TimeFlowFields.add(server, field(area, 4, entity -> entity != exempt));
		UUID slow = TimeFlowFields.add(server, field(area, 0.25F, entity -> entity == exempt));
		try {
			helper.assertTrue(rate(level, -3, 4) == 0.25F, "The overlap did not choose the slowest rate at the inclusive boundary");
			helper.assertTrue(rate(level, -4, 4) == 1.0F, "A field crossed the chunk boundary");
			helper.assertTrue(TimeFlowFields.entityRate(affected) == 4.0F, "An exempt field masked other applicable fields");
			helper.assertTrue(TimeFlowFields.entityRate(exempt) == 0.25F, "The per-entity exemption was ignored");
			helper.assertTrue(TimeFlowFields.remove(server, slow), "Could not remove the slower field");
			helper.assertTrue(rate(level, -3, 4) == 4 && Float.isNaN(TimeFlowFields.entityRate(exempt)),
					"Removing a field left its block or entity rate behind");
			helper.assertTrue(TimeFlowFields.update(server, fast, field(Scope.dimension(Level.NETHER), 2, entity -> true)),
					"Could not update the field");
			helper.assertTrue(rate(level, -3, 4) == 1.0F, "A dimension field applied in the wrong dimension");
			ServerLevel nether = server.getLevel(Level.NETHER);
			helper.assertTrue(nether != null && rate(nether, -3, 4) == 2.0F, "The Nether field did not apply");
			helper.assertTrue(TimeFlowFields.update(server, fast, field(Scope.universe(), 2, entity -> true)),
					"Could not update the field to all dimensions");
			helper.assertTrue(rate(level, -4, 4) == 2.0F && rate(nether, -4, 4) == 2.0F,
					"The universe field did not apply in both dimensions");
		}
		finally {
			TimeFlowFields.remove(server, slow);
			TimeFlowFields.remove(server, fast);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowChangesBlockAndFluidSchedulesOnlyInsideItsChunk(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos inside = helper.absolutePos(new BlockPos(1, 1, 1)).atY(270);
		BlockPos outside = inside.offset(16, 0, 0);
		BlockPos alreadyQueued = inside.above();
		BlockPos slowed = inside.above(2);
		LevelChunkTicks<Block> insideBlocks = (LevelChunkTicks<Block>) level.getChunkAt(inside).getBlockTicks();
		LevelChunkTicks<Block> outsideBlocks = (LevelChunkTicks<Block>) level.getChunkAt(outside).getBlockTicks();
		var insideFluids = (LevelChunkTicks<Fluid>) level.getChunkAt(inside).getFluidTicks();
		var outsideFluids = (LevelChunkTicks<Fluid>) level.getChunkAt(outside).getFluidTicks();
		long now = level.getGameTime();
		level.scheduleTick(alreadyQueued, Blocks.STONE_BUTTON, 40);
		UUID id = TimeFlowFields.add(level.getServer(), field(Scope.area(level.dimension(), new ChunkPos(inside), 0), 4, entity -> true));
		try {
			level.scheduleTick(inside, Blocks.STONE_BUTTON, 40);
			level.scheduleTick(outside, Blocks.STONE_BUTTON, 40);
			level.scheduleTick(inside, Fluids.WATER, 40);
			level.scheduleTick(outside, Fluids.WATER, 40);
			helper.assertTrue(scheduledDelay(insideBlocks, inside, now) == 10
					&& scheduledDelay(outsideBlocks, outside, now) == 40, "Block delays were not scoped");
			helper.assertTrue(scheduledDelay(insideFluids, inside, now) == 10
					&& scheduledDelay(outsideFluids, outside, now) == 40, "Fluid delays were not scoped");
			helper.assertTrue(scheduledDelay(insideBlocks, alreadyQueued, now) == 10, "Existing work ignored field entry");
			TimeFlowFields.update(level.getServer(), id, field(Scope.area(level.dimension(), new ChunkPos(inside), 0),
					0.25F, entity -> true));
			level.scheduleTick(slowed, Blocks.STONE_BUTTON, 40);
			level.scheduleTick(slowed, Fluids.WATER, 40);
			helper.assertTrue(scheduledDelay(insideBlocks, alreadyQueued, now) == 160
					&& scheduledDelay(insideFluids, inside, now) == 160 && scheduledDelay(insideBlocks, slowed, now) == 160
					&& scheduledDelay(insideFluids, slowed, now) == 160, "The slow field did not extend both delays");
		}
		finally {
			TimeFlowFields.remove(level.getServer(), id);
			insideBlocks.removeIf(tick -> tick.pos().equals(inside) || tick.pos().equals(alreadyQueued)
					|| tick.pos().equals(slowed));
			outsideBlocks.removeIf(tick -> tick.pos().equals(outside));
			insideFluids.removeIf(tick -> tick.pos().equals(inside) || tick.pos().equals(slowed));
			outsideFluids.removeIf(tick -> tick.pos().equals(outside));
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowSpeedsUpOnlyCoveredFurnaces(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos inside = helper.absolutePos(new BlockPos(1, 1, 1)).atY(270);
		BlockPos outside = inside.offset(16, 0, 0);
		FurnaceBlockEntity fast = furnace(level, inside);
		FurnaceBlockEntity plain = furnace(level, outside);
		UUID id = TimeFlowFields.add(level.getServer(),
				field(Scope.area(level.dimension(), new ChunkPos(inside), 0), 4, entity -> true));
		helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo info) {}
			@Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
			@Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }

			private void close() {
				TimeFlowFields.remove(level.getServer(), id);
				fast.clearContent();
				plain.clearContent();
				level.removeBlock(inside, false);
				level.removeBlock(outside, false);
			}
		});
		helper.runAfterDelay(2, () -> {
			int baseline = cookTime(level, plain);
			int accelerated = cookTime(level, fast);
			helper.runAfterDelay(6, () -> {
				int plainTicks = cookTime(level, plain) - baseline;
				int fastTicks = cookTime(level, fast) - accelerated;
				helper.assertTrue(plainTicks == 6 && fastTicks == 24,
						"Expected 6 and 24 furnace ticks, got " + plainTicks + " and " + fastTicks);
				TimeFlowFields.update(level.getServer(), id, field(Scope.area(level.dimension(), new ChunkPos(inside), 0),
						0.5F, entity -> true));
				helper.runAfterDelay(6, () -> {
					int slowTicks = cookTime(level, fast) - accelerated - fastTicks;
					helper.assertTrue(slowTicks == 3 && cookTime(level, plain) - baseline - plainTicks == 6,
							"Expected 3 slowed furnace ticks while the outside furnace stayed at rate 1, got " + slowTicks);
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowRandomTickWorkHasARegionalBudget(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var chunk = level.getChunkAt(helper.absolutePos(new BlockPos(1, 1, 1)));
		int passes = 1;
		for (var section : chunk.getSections()) {
			if (section.isRandomlyTicking()) {
				passes++;
			}
		}
		UUID id = TimeFlowFields.add(level.getServer(), field(Scope.universe(), 64, entity -> true));
		try {
			int budget = LevelTickRateState.MAX_EXTRA_REGIONAL_RANDOM_TICKS;
			int extra = 0;
			// at 64 times a chunk asks for 189 extra passes each time: often enough to use the budget up
			for (int asked = 0; asked <= budget; asked += 189 * passes) {
				int speed = LevelTickRateState.randomTickSpeed(level, chunk, 3);
				helper.assertTrue(speed >= 3 && speed <= 192, "The random tick budget broke the baseline or field rate");
				extra += (speed - 3) * passes;
			}
			helper.assertTrue(extra <= budget && budget - extra < passes,
					"Expected up to one chunk pass short of " + budget + " attempts, got " + extra);
			helper.assertTrue(LevelTickRateState.randomTickSpeed(level, chunk, 0) == 0,
					"A field ignored the zero random tick gamerule");
		}
		finally {
			TimeFlowFields.remove(level.getServer(), id);
		}
		helper.succeed();
	}

	private static Field field(Scope scope, float rate, Predicate<Entity> affects) {
		return new Field(JojoMod.resLoc("gametest_time_flow"), scope, rate, affects);
	}

	private static float rate(ServerLevel level, int x, int z) {
		return LevelTimeRates.rateAt(LevelTimeRates.Channel.RANDOM_TICKS, level, x, z);
	}

	private static long scheduledDelay(LevelChunkTicks<?> ticks, BlockPos pos, long now) {
		return ticks.getAll().filter(tick -> tick.pos().equals(pos)).findFirst().orElseThrow().triggerTick() - now;
	}

	private static FurnaceBlockEntity furnace(ServerLevel level, BlockPos pos) {
		level.setBlock(pos, Blocks.FURNACE.defaultBlockState(), Block.UPDATE_CLIENTS);
		FurnaceBlockEntity furnace = (FurnaceBlockEntity) level.getBlockEntity(pos);
		furnace.setItem(0, new ItemStack(Items.BEEF, 3));
		furnace.setItem(1, new ItemStack(Items.COAL));
		return furnace;
	}

	private static int cookTime(ServerLevel level, FurnaceBlockEntity furnace) {
		return furnace.saveWithoutMetadata(level.registryAccess()).getInt("CookTime");
	}
}
