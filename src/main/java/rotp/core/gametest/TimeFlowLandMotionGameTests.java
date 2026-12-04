package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.gametest.TimeFlowSyncedBodies.Step;
import rotp.core.subsystems.time.MotionTimeScale;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowLandMotionGameTests {
	private static final String BATCH = "time_flow_land_motion";

	private TimeFlowLandMotionGameTests() {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowHeldJumpCooldownCountsFilmTicks(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			// A low ceiling makes each hop shorter than the ten-tick cooldown, on an ordinary stone floor.
			arena.floor().set(0, 2, 0, Blocks.STONE.defaultBlockState());
			BiConsumer<Player, Integer> hold = (body, tick) -> body.setJumping(true);
			List<Integer> vanilla = takeoffs(run(helper, arena, "vanilla hops", 1.0F, 80,
					body -> body.setOnGround(true), hold));
			helper.assertTrue(vanilla.equals(List.of(0, 10, 20, 30, 40, 50, 60, 70)),
					"Fixture: expected cooldown-limited hops every ten ticks, got " + vanilla);
			List<String> faults = new ArrayList<>();
			for (float rate : new float[] { 4.0F, 2.0F, 0.5F, 0.25F }) {
				List<Integer> observed = takeoffs(run(helper, arena, "held jump at " + rate, rate, (int) (80 / rate),
						body -> body.setOnGround(true), hold));
				List<Integer> expected = vanilla.stream().map(tick -> (int) Math.ceil(tick / rate)).toList();
				if (!observed.equals(expected)) {
					faults.add("x" + rate + " jumped on " + observed + ", film ticks " + expected);
				}
			}
			helper.assertTrue(faults.isEmpty(), "Held jump cooldown left the film cadence: " + faults);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFastFallKeepsTheFullGravity(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			for (double bonus : new double[] { 0.0, 0.04 }) {
				Vec3 start = arena.start().add(0.0, 100.0, 0.0);
				Consumer<Player> release = body -> {
					body.setPos(start);
					if (bonus != 0.0) {
						body.getAttribute(Attributes.GRAVITY).addTransientModifier(new AttributeModifier(
								JojoMod.resLoc("gametest_gravity_bonus"), bonus, AttributeModifier.Operation.ADD_VALUE));
					}
				};
				List<Step> vanilla = run(helper, arena, "vanilla free fall", 1.0F, 40, release, (body, tick) -> {});
				List<Step> fast = run(helper, arena, "free fall at x4", 4.0F, 10, release, (body, tick) -> {});
				double gravity = -fast.getFirst().motion().y / MotionTimeScale.airDrag(4.0F);
				double expectedGravity = -16.0 * vanilla.getFirst().motion().y / MotionTimeScale.AIR_DRAG;
				if (Math.abs(gravity - expectedGravity) > 1.0E-6) {
					faults.add("gravity with bonus " + bonus + " was " + gravity + ", film gravity " + expectedGravity);
				}
				double worstExcess = 0.0;
				for (int tick = 0; tick < fast.size(); tick++) {
					int filmTick = (tick + 1) * 4;
					double gap = Math.abs(fast.get(tick).position().y - vanilla.get(filmTick - 1).position().y);
					// The existing dry-air integrator moves before applying acceleration. Its error accumulates
					// within the macro step even under full gravity, and grows with the gravity of the course.
					double tolerance = (0.58 + 0.10 * filmTick) * (1.0 + bonus / 0.08);
					worstExcess = Math.max(worstExcess, gap - tolerance);
				}
				if (worstExcess > 0.0) {
					faults.add(String.format("fall with bonus %.2f exceeded the path tolerance by %.3f blocks", bonus, worstExcess));
				}
			}
			double vanillaApex = jumpApex(helper, arena, 1.0F, 24);
			double fastApex = jumpApex(helper, arena, 4.0F, 6);
			if (Math.abs(vanillaApex - fastApex) > 0.015) {
				faults.add("jump at x4 reached " + fastApex + ", vanilla apex " + vanillaApex);
			}
			helper.assertTrue(faults.isEmpty(), "Fast free fall left the film path: " + faults);
		}
		helper.succeed();
	}

	private static double jumpApex(GameTestHelper helper, Arena arena, float rate, int ticks) {
		return run(helper, arena, "jump at " + rate, rate, ticks, body -> body.setOnGround(true),
				(body, tick) -> body.setJumping(tick == 0)).stream()
				.mapToDouble(step -> step.position().y - arena.start().y).max().orElseThrow();
	}

	private static List<Integer> takeoffs(List<Step> steps) {
		List<Integer> result = new ArrayList<>();
		for (int tick = 0; tick < steps.size(); tick++) {
			if ((tick == 0 || steps.get(tick - 1).onGround()) && !steps.get(tick).onGround()) {
				result.add(tick);
			}
		}
		return result;
	}

	private static List<Step> run(GameTestHelper helper, Arena arena, String label, float rate, int ticks,
			Consumer<Player> start, BiConsumer<Player, Integer> steer) {
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
			return bodies.runMotion(helper, label, rate, ticks, start, steer);
		}
	}
}
