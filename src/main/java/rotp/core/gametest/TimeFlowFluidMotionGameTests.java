package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;

/**
 * A player in a time-flow field moves in water and lava as vanilla does, sped up or slowed down: at 4 times each tick
 * ends where vanilla's every fourth tick does, slowed to a quarter every fourth tick ends where vanilla's every tick
 * does. A tick is a macro step of r vanilla ticks, so the two meet within a tolerance, not to the bit. And holding jump at
 * a surface bobs there as vanilla does, never down to the bottom of the pool.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowFluidMotionGameTests {
	private static final String BATCH = "time_flow_fluid_motion";
	private static final BlockState WATER = Blocks.WATER.defaultBlockState();
	private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();
	private static final int COLUMN_FILM_TICKS = 8;

	private TimeFlowFluidMotionGameTests() {}

	/** Where a course is built, where the body starts on it and what it is told each tick. */
	private record Course(String name, BlockState fluid, int depth, BiConsumer<Player, Vec3> start, Consumer<Player> steer,
			int vanillaTicks, double tolerance, int... rates) {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFluidMotionFollowsVanillasTicksAtTheRate(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		for (Course course : List.of(
				new Course("wading in water", WATER, 3, TimeFlowFluidMotionGameTests::onFloor, body -> body.zza = 1.0F,
						64, 0.15, 4, 2),
				new Course("wading in lava", LAVA, 3, TimeFlowFluidMotionGameTests::onFloor, body -> body.zza = 1.0F,
						64, 0.05, 4, 2),
				new Course("rising in water", WATER, 6, TimeFlowFluidMotionGameTests::onFloor,
						body -> body.setJumping(true), 24, 0.4, 4, 2),
				new Course("rising in lava", LAVA, 6, TimeFlowFluidMotionGameTests::onFloor, body -> {
					body.zza = 1.0F;
					body.setJumping(true);
				}, 48, 0.07, 2),
				new Course("swimming down in water", WATER, 6, (body, start) -> {
					body.moveTo(start.x, start.y + 4.0, start.z, 0.0F, 0.0F);
					body.setOnGround(false);
				}, body -> {
					body.setSprinting(true);
					body.setXRot(20.0F);
					body.zza = 1.0F;
				}, 32, 0.3, 4, 2))) {
			for (int r : course.rates()) {
				// at r times: each tick against vanilla's every r-th
				double[][] plain = run(helper, course, 1.0F, course.vanillaTicks());
				double[][] fast = run(helper, course, r, course.vanillaTicks() / r);
				check(faults, course, "x" + r, plain, fast, r, false);
				// at 1/r: every r-th tick against vanilla's each
				double[][] slow = run(helper, course, 1.0F / r, course.vanillaTicks() * r);
				check(faults, course, "x1/" + r, plain, slow, r, true);
			}
		}
		helper.assertTrue(faults.isEmpty(), "A field moved a player in a fluid off vanilla's path: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFastLavaRiseFollowsTheFilm(GameTestHelper helper) {
		Course course = new Course("rising in lava", LAVA, 6, TimeFlowFluidMotionGameTests::onFloor,
				body -> {
					body.zza = 1.0F;
					body.setJumping(true);
				}, 48, 0.25, 4);
		List<String> faults = new ArrayList<>();
		check(faults, course, "x4", run(helper, course, 1.0F, 48, true), run(helper, course, 4.0F, 12, true), 4, false);
		helper.assertTrue(faults.isEmpty(), "Fast lava rise left the film path: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFluidSurfaceBobStaysAtTheSurface(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		for (Block fluid : new Block[] { Blocks.WATER, Blocks.LAVA }) {
			Course course = new Course("holding jump in " + fluid, fluid.defaultBlockState(), 3,
					TimeFlowFluidMotionGameTests::onFloor,
					body -> body.setJumping(true), 160, 0.0);
			double[] plain = bob(run(helper, course, 1.0F, 160));
			helper.assertTrue(plain[0] > 1.5, "Fixture: vanilla did not reach the surface of the " + fluid);
			for (int r : new int[] { 4, 2 }) {
				double[] fast = bob(run(helper, course, r, 160 / r));
				// Below vanilla's lowest point by more than half a block, or at the bottom, is a dive, not a bob.
				if (fast[0] < plain[0] - 0.5 || fast[1] > plain[1] + 0.5) {
					faults.add(String.format("%s at x%d bobbed between %.2f and %.2f, vanilla between %.2f and %.2f",
							course.name(), r, fast[0], fast[1], plain[0], plain[1]));
				}
			}
		}
		helper.assertTrue(faults.isEmpty(), "Holding jump at a fluid's surface in a field did not bob as vanilla does: "
				+ faults);
		helper.succeed();
	}

	/**
	 * Walking into a wall too high to climb while holding jump: each time the player comes up, travel lifts it out of
	 * the fluid against the wall, and once out it rises on as from a jump, then falls back in.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFluidLiftAgainstAWallBobsAsHighAsVanilla(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		for (Block fluid : new Block[] { Blocks.WATER, Blocks.LAVA }) {
			Course course = new Course("holding jump against a wall in " + fluid, fluid.defaultBlockState(), 3,
					TimeFlowFluidMotionGameTests::onFloor, body -> {
						body.zza = 1.0F;
						body.setJumping(true);
					}, 160, 0.0);
			double[] plain = bob(run(helper, course, 1.0F, 160, false, TimeFlowFluidMotionGameTests::wallAhead));
			helper.assertTrue(plain[1] > 3.3, "Fixture: vanilla was not lifted out of the " + fluid + " against the wall: "
					+ plain[1]);
			for (int r : new int[] { 4, 2 }) {
				double[] fast = bob(run(helper, course, r, 160 / r, false, TimeFlowFluidMotionGameTests::wallAhead));
				if (fast[0] < plain[0] - 0.5 || fast[1] > plain[1] + 0.5) {
					faults.add(String.format("%s at x%d bobbed between %.2f and %.2f, vanilla between %.2f and %.2f",
							course.name(), r, fast[0], fast[1], plain[0], plain[1]));
				}
			}
		}
		helper.assertTrue(faults.isEmpty(), "Lifted out of a fluid against a wall, a player in a field did not bob as high"
				+ " as vanilla does: " + faults);
		helper.succeed();
	}

	// Across the corridor a block ahead, four blocks higher than the fluid.
	private static void wallAhead(Arena arena) {
		for (int x = -1; x <= 1; x++) {
			for (int y = 0; y < 7; y++) {
				arena.set(x, y, 1, Blocks.STONE.defaultBlockState());
			}
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFluidBubbleColumnLiftsAtTheRate(GameTestHelper helper) {
		BlockState column = Blocks.BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, false);
		ColumnRise vanilla = columnRise(helper, column, 1.0F);
		helper.assertTrue(vanilla.settledLift() > 0.05, "Fixture: the column did not lift the player: " + vanilla);
		List<String> faults = new ArrayList<>();
		for (float rate : new float[] { 4.0F, 2.0F, 0.5F, 0.25F }) {
			ColumnRise rise = columnRise(helper, column, rate);
			// Keep D28's accelerated guard and check the repaired slow courses within two percent.
			double tolerance = rate < 1.0F ? 0.02 : 0.1;
			double expectedLift = vanilla.settledLift() * rate;
			if (Math.abs(rise.settledLift() - expectedLift) >= tolerance * expectedLift) {
				faults.add("x" + rate + " lifted " + rise.settledLift() + " per tick, expected " + expectedLift);
			}
			int fieldStride = rate < 1.0F ? Math.round(1.0F / rate) : 1;
			for (int tick = fieldStride; tick <= rise.path().size(); tick += fieldStride) {
				int filmTick = Math.round(tick * rate);
				double expected = vanilla.path().get(filmTick - 1);
				double observed = rise.path().get(tick - 1);
				if (Math.abs(observed - expected) >= tolerance * expected) {
					faults.add("x" + rate + " rose " + observed + " at film tick " + filmTick + ", expected " + expected);
					break;
				}
			}
		}
		helper.assertTrue(faults.isEmpty(), "Bubble column lift left the film path: " + faults);
		helper.succeed();
	}

	private record ColumnRise(double settledLift, List<Double> path) {}

	// Keep the place fixed while the speed settles, then let the player travel up the column.
	private static ColumnRise columnRise(GameTestHelper helper, BlockState column, float rate) {
		try (Arena arena = new Arena(helper)) {
			arena.floor().fill(column, 12);
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				Vec3 origin = arena.start().add(0.0, 2.0, 0.0);
				int warmup = 96;
				int ticks = warmup + Math.round(COLUMN_FILM_TICKS / rate);
				List<TimeFlowSyncedBodies.Step> steps = bodies.runMotion(helper, "bubble column at " + rate, rate, ticks,
						body -> {}, (body, tick) -> {
							if (tick <= warmup) {
								body.setPos(origin);
								body.setOnGround(false);
							}
						});
				return new ColumnRise(steps.get(warmup - 1).position().y - origin.y, steps.subList(warmup, ticks).stream()
						.map(step -> step.position().y - origin.y).toList());
			}
		}
	}

	// The lowest and highest feet once the body first came up to the surface (within a block of the top), until the end.
	private static double[] bob(double[][] steps) {
		double top = 0.0;
		for (double[] step : steps) {
			top = Math.max(top, step[1]);
		}
		double low = Double.POSITIVE_INFINITY;
		double high = Double.NEGATIVE_INFINITY;
		boolean up = false;
		for (double[] step : steps) {
			up |= step[1] > top - 1.0;
			if (up) {
				low = Math.min(low, step[1]);
				high = Math.max(high, step[1]);
			}
		}
		return new double[] { low, high };
	}

	private static void check(List<String> faults, Course course, String label, double[][] plain, double[][] other,
			int r, boolean slowed) {
		double worst = 0.0;
		int at = -1;
		int ticks = slowed ? plain.length : other.length;
		for (int k = 0; k < ticks; k++) {
			double[] field = slowed ? other[(k + 1) * r - 1] : other[k];
			double[] vanilla = slowed ? plain[k] : plain[(k + 1) * r - 1];
			double gap = Math.sqrt(square(field[0] - vanilla[0]) + square(field[1] - vanilla[1]) + square(field[2] - vanilla[2]));
			if (gap > worst) {
				worst = gap;
				at = k;
			}
		}
		if (worst > course.tolerance()) {
			faults.add(String.format("%s %s: %.3f from vanilla at its step %d", course.name(), label, worst, at));
		}
	}

	private static double square(double value) {
		return value * value;
	}

	private static double[][] run(GameTestHelper helper, Course course, float rate, int ticks) {
		return run(helper, course, rate, ticks, false);
	}

	private static double[][] run(GameTestHelper helper, Course course, float rate, int ticks, boolean compareClient) {
		return run(helper, course, rate, ticks, compareClient, arena -> {});
	}

	private static double[][] run(GameTestHelper helper, Course course, float rate, int ticks, boolean compareClient,
			Consumer<Arena> build) {
		try (Arena arena = new Arena(helper)) {
			arena.floor().fill(course.fluid(), course.depth());
			build.accept(arena);
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				Vec3 start = arena.start();
				course.start().accept(bodies.server, start);
				if (compareClient) {
					return bodies.runMotion(helper, course.name(), rate, ticks, body -> course.start().accept(body, start),
							(body, tick) -> course.steer().accept(body)).stream()
							.map(step -> step.position().subtract(start)).map(at -> new double[] { at.x, at.y, at.z })
							.toArray(double[][]::new);
				}
				course.start().accept(bodies.server, start);
				double[][] steps = new double[ticks][];
				for (int tick = 0; tick < ticks; tick++) {
					bodies.setRate(rate);
					course.steer().accept(bodies.server);
					bodies.tickServer();
					bodies.drain();
					Vec3 at = bodies.server.position().subtract(start);
					steps[tick] = new double[] { at.x, at.y, at.z };
				}
				return steps;
			}
		}
	}

	private static void onFloor(Player body, Vec3 start) {
		body.moveTo(start.x, start.y, start.z, 0.0F, 0.0F);
		body.setOnGround(true);
	}
}
