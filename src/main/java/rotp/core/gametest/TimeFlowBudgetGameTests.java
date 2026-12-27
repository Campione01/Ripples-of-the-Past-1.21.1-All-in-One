package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFlowVehicles;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowBudgetGameTests {
	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_budget_rider"),
				entity -> entity instanceof Rider rider ? rider.rate : EntityTimeRates.NO_RATE);
	}

	private TimeFlowBudgetGameTests() {}

	@GameTest(template = "empty", batch = "time_flow_budget_bodies")
	public static void extraTicksRepayTheTailAndDrainAfterExit(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		List<Entity> bodies = markers(helper, 108);
		tickAt(level, bodies, 20);
		assertBalance(helper, bodies, 1, 2048, 4);
		Entity last = bodies.getLast();
		helper.assertTrue(last.tickCount == 16 && LevelTickRateState.entityPhase(level, last).owed() == 4,
				"108 clocks at 20x should leave the last clock four steps short");
		// The instance may be re-created from its saved chunk before it gets another turn.
		var saved = last.saveWithoutId(new net.minecraft.nbt.CompoundTag());
		Entity loaded = EntityType.MARKER.create(level);
		loaded.load(saved);
		helper.assertTrue(LevelTickRateState.entityPhase(level, loaded).owed() == 4, "Saving lost the unpaid balance");
		helper.runAfterDelay(1, () -> {
			tickAt(level, bodies, 20);
			assertBalance(helper, bodies, 2, 4096, 8);
			helper.assertTrue(last.tickCount == 40 && LevelTickRateState.entityPhase(level, last).executed() == 23,
					"The last clock lost its place to this tick's new work");
			helper.runAfterDelay(1, () -> {
				bodies.forEach(level::tickNonPassenger);
				assertBalance(helper, bodies, 3, 4104, 0);
				helper.assertTrue(bodies.stream().allMatch(body -> body.tickCount == 41),
						"Two accelerated ticks and one plain tick should leave all bodies at 41");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", batch = "time_flow_budget_rotation")
	public static void fullQueuesRotatePastPreviouslyServedBodies(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		List<Entity> bodies = markers(helper, 100);
		int[] before = new int[bodies.size()];
		for (int tick = 1; tick <= 4; tick++) {
			int round = tick;
			helper.runAfterDelay(tick, () -> {
				tickAt(level, bodies, 64);
				assertBalance(helper, bodies, round, 2048L * round, (6300L - 2048) * round);
				if (round == 2) {
					for (int i = 0; i < bodies.size(); i++) before[i] = bodies.get(i).tickCount;
				}
				if (round == 4) {
					// After round two all 100 bodies owe work. Share 4096 steps over the next two rounds.
					for (int i = 0; i < bodies.size(); i++) {
						int served = bodies.get(i).tickCount - before[i] - 2;
						helper.assertTrue(served == 40 || served == 41, "A full queue gave body " + i + " " + served + " extra steps");
					}
				}
			});
		}
		// The queue now spans several more whole level budgets. The per-body limit must still hold while it drains.
		for (int tick = 5; tick <= 16; tick++) {
			int round = tick;
			helper.runAfterDelay(tick, () -> {
				bodies.forEach(level::tickNonPassenger);
				for (Entity body : bodies) {
					var phase = LevelTickRateState.entityPhase(level, body);
					helper.assertTrue(phase.executed() <= 63 && phase.totalExecuted() + phase.owed() == 252,
							"A body exceeded its catch-up limit or lost work " + phase);
				}
				if (round == 16) {
					assertBalance(helper, bodies, round, 25200, 0);
					helper.succeed();
				}
			});
		}
	}

	@GameTest(template = "empty", batch = "time_flow_budget_vehicles")
	public static void vehiclesRepayMotionWithoutAgingTheirHulls(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 8, 1));
		int[] moves = new int[2];
		Boat boat = new Boat(level, pos.getX(), pos.getY(), pos.getZ()) {
			@Override public void move(MoverType type, Vec3 delta) { moves[0]++; }
		};
		Minecart cart = new Minecart(level, pos.getX(), pos.getY() + 4, pos.getZ()) {
			@Override public void move(MoverType type, Vec3 delta) { moves[1]++; }
		};
		List<Entity> vehicles = List.of(boat, cart);
		exhaustBodyBudget(helper);
		tickAt(level, vehicles, 4);
		int[] denied = { 0 };
		LevelTickRateState.forEachEntityPhase(level, (entity, phase) -> {
			if (vehicles.contains(entity) && phase.executed() == 0 && phase.owed() == 3) denied[0]++;
		});
		helper.assertTrue(moves[0] == 1 && moves[1] == 1 && denied[0] == 2,
				"Empty entity budget should leave three unpaid motion steps on both vehicles");
		helper.runAfterDelay(1, () -> {
			vehicles.forEach(level::tickNonPassenger);
			for (int i = 0; i < vehicles.size(); i++) {
				Entity vehicle = vehicles.get(i);
				var phase = LevelTickRateState.entityPhase(level, vehicle);
				helper.assertTrue(moves[i] == 5 && vehicle.tickCount == 2 && phase.executed() == 3 && phase.owed() == 0
						&& Float.isNaN(TimeFlowVehicles.motionRate(vehicle)),
						"Vehicle did not finish its motion and return control " + vehicle + " " + moves[i] + " " + phase);
			}
			vehicles.forEach(level::tickNonPassenger);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "time_flow_budget_riders")
	public static void passengerDebtWaitsThroughPersonalZero(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 pos = helper.absoluteVec(new Vec3(1, 5, 1));
		Boat mount = new Boat(level, pos.x, pos.y, pos.z);
		Rider rider = new Rider(level);
		rider.setPos(pos);
		onFinish(helper, () -> {
			rider.discard();
			mount.discard();
		});
		helper.assertTrue(level.addFreshEntity(rider) && rider.startRiding(mount, true), "Could not seat the test rider");
		exhaustBodyBudget(helper);
		level.tickNonPassenger(mount);
		helper.assertTrue(rider.rides == 1 && LevelTickRateState.entityPhase(level, rider).owed() == 3,
				"Passenger extras did not share the body budget");
		rider.rate = 0;
		helper.runAfterDelay(1, () -> {
			level.tickNonPassenger(mount);
			helper.assertTrue(rider.rides == 1 && LevelTickRateState.entityPhase(level, rider).owed() == 3,
					"Personal zero consumed or erased the arrears");
			rider.rate = 1;
			level.tickNonPassenger(mount);
			helper.assertTrue(rider.rides == 5 && LevelTickRateState.entityPhase(level, rider).owed() == 0,
					"Releasing the passenger did not restore its three ride ticks");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "time_flow_budget_furnaces")
	public static void furnaceBudgetPreservesEveryCookStep(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		List<FurnaceBlockEntity> ovens = new ArrayList<>();
		// Only the 17 ovens may spend this field's budget. The test grid contains its own ticking machines.
		BlockPos base = GameTestChunkTickets.offGridCell(helper, 32).atY(260);
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(base));
		UUID[] field = new UUID[1];
		onFinish(helper, () -> {
			if (field[0] != null) TimeFlowFields.remove(level.getServer(), field[0]);
			for (FurnaceBlockEntity oven : ovens) {
				oven.clearContent();
				level.removeBlock(oven.getBlockPos(), false);
			}
		});
		for (int i = 0; i < 17; i++) {
			BlockPos pos = base.above(i);
			helper.assertTrue(level.isEmptyBlock(pos), "Fixture expected air at " + pos);
			level.setBlock(pos, Blocks.FURNACE.defaultBlockState(), Block.UPDATE_CLIENTS);
			FurnaceBlockEntity oven = (FurnaceBlockEntity) level.getBlockEntity(pos);
			ovens.add(oven);
			oven.setItem(0, new ItemStack(Items.BEEF, 2));
			oven.setItem(1, new ItemStack(Items.COAL));
		}
		helper.runAfterDelay(2, () -> {
			int[] before = ovens.stream().mapToInt(oven -> cooked(level, oven)).toArray();
			field[0] = addField(level, new ChunkPos(base), 64, List.of());
			helper.runAfterDelay(1, () -> {
				TimeFlowFields.remove(level.getServer(), field[0]);
				field[0] = null;
				long owed = 0;
				for (int i = 0; i < ovens.size(); i++) {
					FurnaceBlockEntity oven = ovens.get(i);
					var phase = LevelTickRateState.blockEntityPhase(level, oven.getBlockPos());
					helper.assertTrue(cooked(level, oven) - before[i] == 1 + phase.executed()
							&& phase.owed() + phase.executed() == 63, "Cook time and the machine phase disagree " + phase);
					owed += phase.owed();
				}
				helper.assertTrue(owed == 47, "17 furnaces at 64x should owe 47 steps, got " + owed);
				helper.runAfterDelay(1, () -> {
					for (int i = 0; i < ovens.size(); i++) {
						FurnaceBlockEntity oven = ovens.get(i);
						helper.assertTrue(cooked(level, oven) - before[i] == 65
								&& LevelTickRateState.blockEntityPhase(level, oven.getBlockPos()).owed() == 0,
								"Furnace did not finish cooking all 65 steps at " + oven.getBlockPos());
					}
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", batch = "time_flow_budget_random")
	public static void regionalBudgetCarriesWholePassesThroughFieldRemoval(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var chunk = level.getChunkAt(helper.absolutePos(new BlockPos(1, 1, 1)));
		ChunkPos pos = chunk.getPos();
		int cost = 1;
		for (var section : chunk.getSections()) if (section.isRandomlyTicking()) cost++;
		int quota = LevelTickRateState.MAX_EXTRA_REGIONAL_RANDOM_TICKS / cost;
		int speed = quota + 4;
		long before = LevelTickRateState.randomPhase(level, pos.x, pos.z).totalExecuted();
		UUID field = addField(level, pos, 2, List.of());
		try {
			int applied = LevelTickRateState.randomTickSpeed(level, chunk, speed);
			helper.assertTrue(applied == speed + quota, "A partial pass escaped the regional budget " + applied);
		}
		finally {
			TimeFlowFields.remove(level.getServer(), field);
		}
		helper.assertTrue(LevelTickRateState.randomTickSpeed(level, chunk, 0) == 0
				&& LevelTickRateState.randomPhase(level, pos.x, pos.z).owed() == 4, "Zero speed erased a pending pass");
		helper.runAfterDelay(1, () -> {
			UUID still = addField(level, pos, 0, List.of());
			try {
				helper.assertTrue(LevelTickRateState.randomTickSpeed(level, chunk, 3) == 0
						&& LevelTickRateState.randomPhase(level, pos.x, pos.z).owed() == 4,
						"Still time consumed a random pass");
			}
			finally {
				TimeFlowFields.remove(level.getServer(), still);
			}
			var next = LevelTickRateState.randomPhase(level, pos.x, pos.z);
			int applied = LevelTickRateState.randomTickSpeed(level, chunk, 3);
			var phase = LevelTickRateState.randomPhase(level, pos.x, pos.z);
			helper.assertTrue(applied == 3 + next.owed() && phase.totalExecuted() - before == speed && phase.owed() == 0,
					"Field removal lost or duplicated pending random work " + phase);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "time_flow_budget_random_debt")
	public static void afterALongFieldAChunkIsPaidNoMoreThanAMinute(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var chunk = level.getChunkAt(helper.absolutePos(new BlockPos(1, 1, 1)));
		ChunkPos pos = chunk.getPos();
		int speed = 3;
		long minute = (long) LevelTickRateState.RANDOM_DEBT_TICKS * speed;
		UUID field = addField(level, pos, 64, List.of());
		try {
			// far more than the budget of this tick and the minute together
			for (int visit = 0; visit < 200; visit++) LevelTickRateState.randomTickSpeed(level, chunk, speed);
		}
		finally {
			TimeFlowFields.remove(level.getServer(), field);
		}
		helper.assertTrue(LevelTickRateState.randomPhase(level, pos.x, pos.z).owed() >= minute, "Setup: the field left no long debt");
		long[] paid = {0};
		for (int tick = 1; tick <= 10; tick++) {
			helper.runAfterDelay(tick, () -> paid[0] += LevelTickRateState.randomTickSpeed(level, chunk, speed) - speed);
		}
		helper.runAfterDelay(11, () -> {
			helper.assertTrue(paid[0] == minute && LevelTickRateState.randomPhase(level, pos.x, pos.z).owed() == 0,
					"The chunk was paid " + paid[0] + " extra random ticks after the field, a minute has " + minute);
			helper.succeed();
		});
	}

	private static void assertBalance(GameTestHelper helper, List<Entity> bodies, int ticks, long served, long debt) {
		ServerLevel level = helper.getLevel();
		long total = 0;
		long unpaid = 0;
		for (Entity body : bodies) {
			var phase = LevelTickRateState.entityPhase(level, body);
			helper.assertTrue(phase.tick() == level.getGameTime() && body.tickCount == ticks + phase.totalExecuted()
					&& phase.executed() <= 63, "Body age and server phase disagree " + phase);
			total += phase.totalExecuted();
			unpaid += phase.owed();
		}
		helper.assertTrue(total == served && unpaid == debt, "Executed " + total + " and owe " + unpaid
				+ ", expected " + served + " and " + debt);
	}

	private static void exhaustBodyBudget(GameTestHelper helper) {
		for (int i = 0; i < 2048; i++) {
			helper.assertTrue(LevelTickRateState.takeExtraEntityTick(helper.getLevel()), "Fixture expected a fresh budget");
		}
	}

	private static List<Entity> markers(GameTestHelper helper, int count) {
		List<Entity> bodies = new ArrayList<>();
		Vec3 pos = helper.absoluteVec(new Vec3(1, 5, 1));
		for (int i = 0; i < count; i++) {
			Entity marker = EntityType.MARKER.create(helper.getLevel());
			marker.setPos(pos);
			bodies.add(marker);
		}
		return bodies;
	}

	private static void tickAt(ServerLevel level, List<Entity> bodies, float rate) {
		UUID id = addField(level, bodies.getFirst().chunkPosition(), rate, bodies);
		try {
			bodies.forEach(level::tickNonPassenger);
		}
		finally {
			TimeFlowFields.remove(level.getServer(), id);
		}
	}

	private static UUID addField(ServerLevel level, ChunkPos chunk, float rate, List<Entity> bodies) {
		return TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(JojoMod.resLoc("gametest_budget"),
				TimeFlowFields.Scope.area(level.dimension(), chunk, 0), rate, bodies::contains));
	}

	private static int cooked(ServerLevel level, FurnaceBlockEntity oven) {
		return oven.saveWithoutMetadata(level.registryAccess()).getInt("CookTime");
	}

	private static void onFinish(GameTestHelper helper, Runnable cleanup) {
		helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo info) {}
			@Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup.run(); }
			@Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup.run(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { cleanup.run(); }
		});
	}

	private static final class Rider extends Pig {
		private float rate = 4;
		private int rides;

		Rider(ServerLevel level) {
			super(EntityType.PIG, level);
		}

		@Override public void rideTick() { rides++; }
	}
}
