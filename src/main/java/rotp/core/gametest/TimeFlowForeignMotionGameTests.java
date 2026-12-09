package rotp.core.gametest;

import static rotp.core.gametest.TimeFlowMovementModesGameTests.RATES;
import static rotp.core.gametest.TimeFlowMovementModesGameTests.assertCourse;
import static rotp.core.gametest.TimeFlowMovementModesGameTests.gliding;
import static rotp.core.gametest.TimeFlowMovementModesGameTests.report;
import static rotp.core.gametest.TimeFlowMovementModesGameTests.run;
import static rotp.core.gametest.TimeFlowMovementModesGameTests.wholeMotions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowMovementModesGameTests.Course;
import rotp.core.gametest.TimeFlowMovementModesGameTests.Run;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.subsystems.time.ForeignMotion;
import rotp.core.subsystems.time.MotionTimeScale;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * Another mod's own movement of a player in a time-flow field at 4, 2, 1/2 and 1/4 times, against vanilla's film:
 * {@link SimulatedMover}, which the core takes for another mod, sets, pushes and moves the player each tick as such a mod
 * would, from before the player's tick or from PlayerTickEvent.Pre, on the ground, in the air and in a glide. From its
 * second tick on, what it does every tick moves the player as far in each film tick as in vanilla's; the server's
 * player and the client's body move alike.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowForeignMotionGameTests {
	private static final String BATCH = "time_flow_foreign_motion";
	// What the mover does every tick is replayed for each vanilla tick: the way from then on is vanilla's to rounding.
	private static final double SAME_WAY = 1.0E-6;
	// A push's first tick pushes once and the next makes up the rest. A write over the velocity that has settled writes
	// the same value each tick and is taken as a set, which carries a tick slower than vanilla's a little differently.
	private static final double PUSHED_WAY = 0.005;
	private static final double RISE = 0.02;
	// The player's own walk on the film, untouched by a mod that writes only the vertical velocity.
	private static final double WALKED_WAY = 0.01;
	// A glide keeps its speed: what the first tick of a push missed is made up from the drag of each vanilla tick.
	private static final double GLIDED_WAY = 0.002;
	// A set's first tick sets once: in a glide, its vanilla ticks that went unset leave the speed their sink gave.
	private static final double GLIDED_WAY_AFTER_A_SET = 0.01;
	// A set of every tick reaches its own steady value a vanilla tick a tick: at 4 times a fall braked each tick takes
	// four times as many film ticks to settle.
	private static final double BRAKED_WAY = 0.02;
	// A launch's first tick is an impulse: the player leaves the ground a little off vanilla's film tick, and walks that
	// much more or less of its way before the air's drag takes over.
	private static final double TAKEOFF_WAY = 0.02;
	// The way a push added each tick and the same push written over the velocity part by rounding only.
	private static final double SAME_PUSH = 1.0E-9;
	// Blocks of headroom over the floor: a jetpack presses the player's head against the block above.
	private static final int CEILING = 3;
	// Stopped by a ceiling, vanilla's tick leaves a velocity of a tick's gravity under the air's drag.
	private static final double VANILLA_REST = -0.08 * MotionTimeScale.AIR_DRAG;
	private static final Vec3 FALL = new Vec3(0.0, -0.4, 0.0);
	// Another mod's kick sent as a packet: at a rate not 1 the field keeps it otherwise.
	private static final Vec3 KICK = new Vec3(0.0, 0.6, 0.0);
	private static final double READ = 1.0E-9;
	// Vanilla's tracked motion packet keeps a velocity to 1/8000 of a block a tick.
	private static final double TRACKED_PACKET = 0.002;

	private TimeFlowForeignMotionGameTests() {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowForeignHorizontalMotionFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("dashing, set every tick", arena.start()).ticks(24).settled()
					.steer((body, tick) -> SimulatedMover.dash(body)).steady(8, SAME_WAY), faults);
			assertCourse(helper, new Course("thrust by a push every tick", arena.start()).ticks(24).settled()
					.steer((body, tick) -> SimulatedMover.thrust(body)).steady(12, PUSHED_WAY), faults);
			assertCourse(helper, new Course("thrust written over the velocity every tick", arena.start()).ticks(24)
					.settled().steer((body, tick) -> SimulatedMover.thrustByWrite(body)).steady(12, PUSHED_WAY), faults);
			assertCourse(helper, new Course("steered by moveRelative every tick", arena.start()).ticks(24).settled()
					.steer((body, tick) -> SimulatedMover.steer(body)).steady(12, PUSHED_WAY), faults);
			assertCourse(helper, new Course("moved along a zipline every tick", arena.start()).ticks(24).settled()
					.steer((body, tick) -> SimulatedMover.zipline(body)).steady(8, SAME_WAY), faults);
			try {
				assertCourse(helper, new Course("thrust from PlayerTickEvent.Pre", arena.start()).ticks(24).settled()
						.start((test, bodies) -> {
							SimulatedMover.atTickStart(bodies.server, SimulatedMover::thrust);
							SimulatedMover.atTickStart(bodies.twin, SimulatedMover::thrust);
							return () -> {};
						}).steady(12, PUSHED_WAY), faults);
			}
			finally {
				SimulatedMover.stopAll();
			}
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowForeignVerticalMotionFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("hovering, a fall held to a speed", arena.start().add(0.0, 8.0, 0.0))
					.ticks(24).place(TimeFlowMovementModesGameTests::floating)
					.steer((body, tick) -> SimulatedMover.hover(body)).steady(12, SAME_WAY), faults);
			assertCourse(helper, new Course("flying a jetpack up to its cap", arena.start()).ticks(32).settled()
					.steer((body, tick) -> SimulatedMover.jetpack(body)).steady(20, SAME_WAY), faults);
			assertCourse(helper, new Course("lifted against gravity every tick", arena.start().add(0.0, 2.0, 0.0))
					.ticks(24).place(TimeFlowMovementModesGameTests::floating)
					.steer((body, tick) -> SimulatedMover.lift(body)).steady(8, SAME_WAY), faults);
			// A write of a share of what it read sets a new value each tick until the fall settles.
			assertCourse(helper, new Course("a fall braked to half each tick", arena.start().add(0.0, 8.0, 0.0))
					.ticks(48).place(TimeFlowMovementModesGameTests::floating)
					.steer((body, tick) -> SimulatedMover.brake(body)).steady(32, BRAKED_WAY), faults);
			assertCourse(helper, new Course("a slow fall braked to half each tick", arena.start().add(0.0, 8.0, 0.0))
					.ticks(48).place((body, origin, rate) -> {
						TimeFlowMovementModesGameTests.floating(body, origin, rate);
						body.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 2_000));
					}).steer((body, tick) -> SimulatedMover.brake(body)).steady(32, BRAKED_WAY), faults);
			// The jetpack writes back the horizontal velocity it read, which the player's own input then steers.
			assertCourse(helper, new Course("flying a jetpack forward", arena.start()).ticks(32).settled()
					.steer((body, tick) -> {
						body.zza = 1.0F;
						SimulatedMover.jetpack(body);
					}).steady(20, TAKEOFF_WAY), faults);
			// The dash writes back the vertical velocity it read: no vertical write, so the jump is the player's own.
			assertCourse(helper, new Course("jumping while dashing", arena.start()).ticks(24).settled()
					.steer((body, tick) -> {
						SimulatedMover.dash(body);
						body.setJumping(tick == 8.0F);
					}).apex(RISE), faults);
			// The hover writes back the horizontal velocity it read: no horizontal write, so the walk is the player's own.
			assertCourse(helper, new Course("walking off under a hover", arena.start()).ticks(24).settled()
					.steer((body, tick) -> {
						SimulatedMover.hover(body);
						body.zza = tick >= 8.0F ? 1.0F : 0.0F;
					}).film(WALKED_WAY, Double.NaN), faults);
			Course doubleJump = new Course("jumping again in the air", arena.start()).ticks(24).settled()
					.steer((body, tick) -> {
						body.setJumping(tick == 0.0F);
						if (tick == 8.0F) {
							SimulatedMover.doubleJump(body);
						}
					});
			Run vanilla = assertCourse(helper, doubleJump, faults);
			double vanillaRise = vanilla.apex() - vanilla.film()[8].y;
			for (float rate : RATES) {
				Run actual = run(helper, doubleJump, rate);
				double rise = actual.apex() - actual.film()[8].y;
				JojoMod.LOGGER.info(String.format(Locale.ROOT, "[foreign-motion] second jump at x%s rose %.6f, vanilla %.6f",
						rate, rise, vanillaRise));
				if (Math.abs(rise - vanillaRise) > RISE) {
					faults.add("the second jump at x" + rate + " rose " + rise + ", vanilla's " + vanillaRise);
				}
			}
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowForeignMotionInAGlideFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			Vec3 high = arena.start().add(0.0, 72.0, 0.0);
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("gliding with a push every tick", high).ticks(24)
					.place(gliding(0.0F, new Vec3(0.0, 0.0, 0.8)))
					.steer((body, tick) -> SimulatedMover.thrust(body)).steady(8, GLIDED_WAY), faults);
			assertCourse(helper, new Course("gliding lifted every tick", high).ticks(24)
					.place(gliding(0.0F, new Vec3(0.0, 0.0, 0.8)))
					.steer((body, tick) -> SimulatedMover.lift(body)).steady(8, GLIDED_WAY), faults);
			assertCourse(helper, new Course("gliding with its sink held", high).ticks(24)
					.place(gliding(10.0F, new Vec3(0.0, 0.0, 0.8)))
					.steer((body, tick) -> SimulatedMover.hover(body)).steady(8, GLIDED_WAY_AFTER_A_SET), faults);
			assertCourse(helper, new Course("gliding on a jetpack up to its cap", high).ticks(24)
					.place(gliding(0.0F, new Vec3(0.0, 0.0, 0.8)))
					.steer((body, tick) -> SimulatedMover.jetpack(body)).steady(8, GLIDED_WAY_AFTER_A_SET), faults);
			report(helper, faults);
		}
	}

	/**
	 * A mod that writes what it read with a push added does what one that adds the push does: from its second tick
	 * the write is taken for a push, not for a set of a new value each tick.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowForeignPushWrittenOverTheVelocityIsAPush(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			Vec3 high = arena.start().add(0.0, 40.0, 0.0);
			Course added = new Course("held up by a push every tick", high).ticks(24)
					.place(TimeFlowMovementModesGameTests::floating).steer((body, tick) -> SimulatedMover.support(body));
			Course written = new Course("held up by the push written over the velocity", high).ticks(24)
					.place(TimeFlowMovementModesGameTests::floating)
					.steer((body, tick) -> SimulatedMover.supportByWrite(body));
			Run vanilla = run(helper, added, 1.0F);
			helper.assertTrue(vanilla.film()[24].y < -2.0 && gap(vanilla, run(helper, written, 1.0F)) <= SAME_PUSH,
					"Fixture: in vanilla the two did not fall alike, or did not fall: " + vanilla.film()[24]);
			List<String> faults = new ArrayList<>();
			for (float rate : RATES) {
				double gap = gap(run(helper, added, rate), run(helper, written, rate));
				JojoMod.LOGGER.info(String.format(Locale.ROOT, "[foreign-motion] a push written or added at x%s: gap %.9f",
						rate, gap));
				if (gap > SAME_PUSH) {
					faults.add("at x" + rate + " the push written over the velocity moved " + gap + " off the added push's");
				}
			}
			report(helper, faults);
		}
	}

	/**
	 * A jetpack that presses the player against a ceiling writes the same lift each tick, which the ceiling stops: what
	 * it reads next is the rest vanilla's tick leaves under the ceiling, and the player stays where vanilla's does.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowForeignSetUnderACeilingReadsVanillasRest(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			for (int z : new int[] { -1, 0, 1, 13, 14, 15 }) {
				for (int x = -1; x <= 1; x++) {
					arena.set(x, CEILING, z, Blocks.STONE.defaultBlockState());
				}
			}
			double[] read = { Double.NaN };
			Course pressed = new Course("a jetpack pressed against a ceiling", arena.start()).ticks(32).settled()
					.steer((body, tick) -> {
						double vertical = SimulatedMover.jetpack(body);
						if (body instanceof ServerPlayer) {
							read[0] = vertical;
						}
					});
			Run vanilla = run(helper, pressed, 1.0F);
			double rest = read[0];
			helper.assertTrue(Math.abs(rest - VANILLA_REST) < READ && vanilla.film()[32].y > CEILING - 2.0,
					"Fixture: vanilla's jetpack did not reach the ceiling and read its rest: read " + rest + ", at "
							+ vanilla.film()[32]);
			List<String> faults = new ArrayList<>();
			for (float rate : RATES) {
				read[0] = Double.NaN;
				Run actual = run(helper, pressed, rate);
				JojoMod.LOGGER.info(String.format(Locale.ROOT,
						"[foreign-motion] a jetpack under a ceiling at x%s read %.9f, vanilla %.9f", rate, read[0], rest));
				if (!(Math.abs(read[0] - rest) < READ)) {
					faults.add("at x" + rate + " the jetpack read " + read[0] + " under the ceiling, vanilla " + rest);
				}
				if (actual.film()[32].distanceTo(vanilla.film()[32]) > SAME_WAY) {
					faults.add("at x" + rate + " the jetpack held the player at " + actual.film()[32] + ", vanilla at "
							+ vanilla.film()[32]);
				}
			}
			report(helper, faults);
		}
	}

	/**
	 * What another mod does to a field player within another entity's tick, the block entities' tick or the player's
	 * own travel is not put on the film: a read there gets the velocity as it is kept. In the player's own tick and in
	 * none, it gets vanilla's units.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void timeFlowForeignMotionKeepsOutOfOtherTicks(GameTestHelper helper) {
		Arena arena = new Arena(helper);
		TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start().add(0.0, 4.0, 0.0));
		boolean handedOver = false;
		try {
			float rate = 4.0F;
			bodies.setRate(rate);
			ServerPlayer player = bodies.server;
			double field = FALL.y / rate;
			List<String> faults = new ArrayList<>();
			expectRead(faults, "outside any tick", readFalling(player, () -> SimulatedMover.verticalSpeed(player)), field);
			expectRead(faults, "in its own entity tick", readFalling(player, () -> {
				double[] read = { Double.NaN };
				bodies.level.guardEntityTick(ticking -> read[0] = SimulatedMover.verticalSpeed(player), player);
				return read[0];
			}), field);
			expectRead(faults, "in another entity's tick", readFalling(player, () -> {
				double[] read = { Double.NaN };
				bodies.level.guardEntityTick(ticking -> read[0] = SimulatedMover.verticalSpeed(player), bodies.twin);
				return read[0];
			}), FALL.y);
			expectRead(faults, "after another entity's tick", readFalling(player, () -> SimulatedMover.verticalSpeed(player)),
					field);
			expectRead(faults, "in another entity's tick, after its own within it", readFalling(player, () -> {
				double[] read = { Double.NaN };
				bodies.level.guardEntityTick(outer -> {
					bodies.level.guardEntityTick(ticking -> {}, player);
					read[0] = SimulatedMover.verticalSpeed(player);
				}, bodies.twin);
				return read[0];
			}), FALL.y);
			expectRead(faults, "in its own travel", readFalling(player, () -> {
				ForeignMotion.enterTravel(player);
				try {
					return SimulatedMover.verticalSpeed(player);
				}
				finally {
					ForeignMotion.exitTravel(player);
				}
			}), FALL.y);
			// Another mod's kick sent as a packet is taken as its write would be; in its own travel too, which its client
			// is not in when it takes the packet.
			expectKicks(faults, bodies, "outside any tick", () -> SimulatedMover.sendMotion(player, KICK), 1);
			expectKicks(faults, bodies, "in its own entity tick", () -> bodies.level.guardEntityTick(
					ticking -> SimulatedMover.sendMotion(player, KICK), player), 1);
			expectKicks(faults, bodies, "in another entity's tick", () -> bodies.level.guardEntityTick(
					ticking -> SimulatedMover.sendMotion(player, KICK), bodies.twin), 0);
			expectKicks(faults, bodies, "in its own travel", () -> {
				ForeignMotion.enterTravel(player);
				try {
					SimulatedMover.sendMotion(player, KICK);
				}
				finally {
					ForeignMotion.exitTravel(player);
				}
			}, 1);
			bodies.drain();
			double[] inBlockEntities = { Double.NaN };
			BlockPos at = helper.absolutePos(BlockPos.ZERO);
			bodies.level.addBlockEntityTicker(new TickingBlockEntity() {
				private boolean done;

				@Override
				public void tick() {
					done = true;
					inBlockEntities[0] = readFalling(player, () -> SimulatedMover.verticalSpeed(player));
					SimulatedMover.sendMotion(player, KICK);
				}

				@Override
				public boolean isRemoved() {
					return done;
				}

				@Override
				public BlockPos getPos() {
					return at;
				}

				@Override
				public String getType() {
					return "foreign motion probe";
				}
			});
			handedOver = true;
			helper.runAfterDelay(3, () -> {
				try {
					helper.assertFalse(Double.isNaN(inBlockEntities[0]),
							"Fixture: the block entities' tick did not run the probe");
					expectRead(faults, "in the block entities' tick", inBlockEntities[0], FALL.y);
					int wholes = wholeMotions(bodies.drain(), player.getId());
					if (wholes != 0) {
						faults.add("in the block entities' tick another mod's kick was followed by " + wholes
								+ " whole velocities, expected 0");
					}
					report(helper, faults);
				}
				finally {
					bodies.close();
					arena.close();
				}
			});
		}
		finally {
			if (!handedOver) {
				bodies.close();
				arena.close();
			}
		}
	}

	/**
	 * A field that changes its rate moves another mod's move of every tick as far as the rate of each tick it is in,
	 * from the first move after the change, before the player's own tick. A shove from the world, as a shulker box's lid
	 * gives, is not the player's own move and keeps its way. A jetpack's write in the tick a field begins rises as high
	 * as vanilla's; in the tick it ends, it is the velocity, as vanilla's is.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void timeFlowForeignMotionRunsAtEachTicksRate(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				ServerPlayer player = bodies.server;
				boolean first = true;
				for (float rate : new float[] { 4.0F, 2.0F, 0.5F, 1.0F }) {
					bodies.setRate(rate);
					for (int tick = 0; tick < 4; tick++) {
						double from = player.getZ();
						SimulatedMover.zipline(player);
						double way = player.getZ() - from;
						from = player.getZ();
						SimulatedMover.shove(player);
						double shoved = player.getZ() - from;
						bodies.tickServer();
						bodies.drain();
						// The very first move of the series is an impulse: once as it is.
						double expected = first ? SimulatedMover.ZIPLINE : SimulatedMover.ZIPLINE * rate;
						first = false;
						JojoMod.LOGGER.info(String.format(Locale.ROOT,
								"[foreign-motion] a zipline at x%s moved %.9f in tick %d, a shove %.9f", rate, way, tick, shoved));
						if (Math.abs(way - expected) > SAME_WAY) {
							faults.add("at x" + rate + " the zipline moved " + way + " in tick " + tick + ", expected " + expected);
						}
						if (Math.abs(shoved - SimulatedMover.SHOVE) > SAME_WAY) {
							faults.add("at x" + rate + " the shove moved " + shoved + ", the world's " + SimulatedMover.SHOVE);
						}
					}
				}
			}
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				ServerPlayer player = bodies.server;
				for (int tick = 0; tick < 2; tick++) {
					bodies.tickServer();
					bodies.drain();
				}
				bodies.setRate(4.0F);
				double written = jetpackWrite(player);
				double expected = TimeFlowPlayerActions.verticalInMotionUnits(player, written);
				JojoMod.LOGGER.info(String.format(Locale.ROOT,
						"[foreign-motion] a jetpack as a field begins wrote %.9f, kept %.9f", written, player.getDeltaMovement().y));
				if (!(Math.abs(player.getDeltaMovement().y - expected) < READ)) {
					faults.add("as the field began the jetpack's " + written + " was kept as " + player.getDeltaMovement().y
							+ ", the field's own " + expected);
				}
				for (int tick = 0; tick < 4; tick++) {
					bodies.tickServer();
					bodies.drain();
					SimulatedMover.jetpack(player);
				}
				bodies.setRate(1.0F);
				written = jetpackWrite(player);
				JojoMod.LOGGER.info(String.format(Locale.ROOT,
						"[foreign-motion] a jetpack as a field ends wrote %.9f, kept %.9f", written, player.getDeltaMovement().y));
				if (player.getDeltaMovement().y != written) {
					faults.add("as the field ended the jetpack's " + written + " was kept as " + player.getDeltaMovement().y);
				}
			}
			// A read takes the rate of the player's tick: in the first tick in the field, the field's, with nothing
			// written to the player before it.
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				ServerPlayer player = bodies.server;
				for (int tick = 0; tick < 2; tick++) {
					bodies.tickServer();
					bodies.drain();
				}
				bodies.setRate(4.0F);
				bodies.tickServer();
				bodies.drain();
				double kept = player.getDeltaMovement().y;
				double expected = TimeFlowPlayerActions.verticalInVanillaUnits(player, kept);
				helper.assertTrue(Math.abs(kept - expected) > RISE, "Fixture: the rest the field's tick left, " + kept
						+ ", reads as itself");
				double read = SimulatedMover.verticalSpeed(player);
				if (!(Math.abs(read - expected) < READ)) {
					faults.add("in the field's first tick another mod read " + read + " of " + kept + ", expected " + expected);
				}
			}
			report(helper, faults);
		}
	}

	// The jetpack's thrust, and what it wrote: what it read raised by its push, up to its cap
	private static double jetpackWrite(ServerPlayer player) {
		double read = SimulatedMover.jetpack(player);
		return Math.min(read + SimulatedMover.JETPACK_PUSH, SimulatedMover.JETPACK_CAP);
	}

	/**
	 * A mixin handler of another mod that writes back the velocity vanilla's own code read for it, as Pehkui's least
	 * speed in aiStep does, writes the velocity as it is kept, not in vanilla's units: it changes nothing. A jump, a fall
	 * and a knock-up go as they go without it.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowForeignWriteBackOfTheKeptVelocityChangesNothing(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			for (String course : new String[] { "jumping", "falling", "knocked back off the ground", "jumping while dashing",
					"falling, read by another mod first", "falling, read first by the mod that writes it back" }) {
				for (float rate : new float[] { 4.0F, 0.25F }) {
					double gap = gap(run(helper, keptCourse(arena, course, false), rate),
							run(helper, keptCourse(arena, course, true), rate));
					JojoMod.LOGGER.info(String.format(Locale.ROOT,
							"[foreign-motion] %s at x%s with the velocity written back as kept: gap %.9f", course, rate, gap));
					if (gap > SAME_PUSH) {
						faults.add(course + " at x" + rate + " with the velocity written back moved " + gap + " off its way");
					}
				}
			}
			report(helper, faults);
		}
	}

	/**
	 * The course, and with it another mod's handler writing back each tick the velocity as vanilla's code reads it. While
	 * dashing, the dash sets the horizontal velocity and keeps the vertical one: as it reads it, or as vanilla's code
	 * read it for a handler, which writes one axis anew and the other as it is kept.
	 */
	private static Course keptCourse(Arena arena, String name, boolean writeBack) {
		TimeFlowMovementModesGameTests.Steer written = (body, tick) -> {
			if (writeBack) {
				SimulatedMover.writeBack(body, body.getDeltaMovement());
			}
		};
		return switch (name) {
			case "jumping while dashing" -> new Course(name, arena.start()).ticks(24).settled().steer((body, tick) -> {
				if (writeBack) {
					SimulatedMover.writeBack(body, new Vec3(0.0, body.getDeltaMovement().y, SimulatedMover.DASH));
				}
				else {
					SimulatedMover.dash(body);
				}
				body.setJumping(tick == 8.0F);
			});
			case "jumping" -> new Course(name, arena.start()).ticks(24).settled().steer((body, tick) -> {
				body.setJumping(tick == 0.0F);
				written.steer(body, tick);
			});
			case "falling" -> new Course(name, arena.start().add(0.0, 8.0, 0.0)).ticks(32)
					.place(TimeFlowMovementModesGameTests::floating).steer(written);
			// One mod reads the fall in vanilla's units, a handler of another writes it back as kept.
			case "falling, read by another mod first" -> new Course(name, arena.start().add(0.0, 8.0, 0.0)).ticks(32)
					.place(TimeFlowMovementModesGameTests::floating).steer((body, tick) -> {
						SimulatedMover.verticalSpeed(body);
						if (writeBack) {
							SimulatedMover.writeBackByAnother(body, body.getDeltaMovement());
						}
					});
			// The mod that reads the fall in one method writes it back as kept in another.
			case "falling, read first by the mod that writes it back" -> new Course(name, arena.start().add(0.0, 8.0, 0.0))
					.ticks(32).place(TimeFlowMovementModesGameTests::floating).steer((body, tick) -> {
						SimulatedMover.verticalSpeed(body);
						if (writeBack) {
							SimulatedMover.writeBack(body, body.getDeltaMovement());
						}
					});
			default -> new Course(name, arena.start()).ticks(24).settled().start((test, bodies) -> {
				bodies.server.knockback(0.4, 0.0, -1.0);
				bodies.server.hurtMarked = true;
				TimeFlowMovementModesGameTests.deliverTrackedMotion(test, bodies);
				return () -> {};
			}).parity(TRACKED_PACKET).steer(written);
		};
	}

	/**
	 * At vanilla's rate the rules walk no stack: whatever another mod and the player's own ticks do to its motion passes
	 * on the rate alone. In a field they walk it, but not for a write of the velocity as it is.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void timeFlowForeignMotionAtVanillasRateWalksNoStack(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				long atVanilla = stackWalks(bodies, 1.0F);
				long inAField = stackWalks(bodies, 4.0F);
				// The reads are this test's own, and still walk a stack in a field: not counted.
				List<Vec3> kept = List.of(bodies.server.getDeltaMovement(), bodies.twin.getDeltaMovement());
				long before = ForeignMotion.stackWalks();
				SimulatedMover.writeBack(bodies.server, kept.get(0));
				SimulatedMover.writeBack(bodies.twin, kept.get(1));
				long unchanged = ForeignMotion.stackWalks() - before;
				JojoMod.LOGGER.info(String.format(Locale.ROOT,
						"[foreign-motion] stacks walked at x1 %d, at x4 %d, for the velocity written as it is %d", atVanilla,
						inAField, unchanged));
				helper.assertTrue(inAField > 0, "Fixture: in a field the moves walked no stack");
				helper.assertTrue(atVanilla == 0, "At vanilla's rate the moves walked " + atVanilla + " stacks");
				helper.assertTrue(unchanged == 0, "A write of the velocity as it is walked " + unchanged + " stacks");
				// A packet another mod sends of a vector the field keeps as it is: no vertical velocity.
				before = ForeignMotion.stackWalks();
				SimulatedMover.sendMotion(bodies.server, new Vec3(0.8, 0.0, 0.0));
				long level = ForeignMotion.stackWalks() - before;
				helper.assertTrue(level == 0, "Another mod's packet of no vertical velocity walked " + level + " stacks");
			}
			helper.succeed();
		}
	}

	// The stacks walked while every move of the mover runs on both bodies, with their own ticks, at this rate
	private static long stackWalks(TimeFlowSyncedBodies bodies, float rate) {
		bodies.setRate(rate);
		TimeFlowPlayerActions.updateMotionAttributes(bodies.server, TimeFlowPlayerActions.motionRate(bodies.server));
		bodies.deliver(bodies.drain());
		long before = ForeignMotion.stackWalks();
		for (int tick = 0; tick < 3; tick++) {
			for (Player body : List.of(bodies.server, bodies.twin)) {
				SimulatedMover.dash(body);
				SimulatedMover.thrust(body);
				SimulatedMover.thrustByWrite(body);
				SimulatedMover.steer(body);
				SimulatedMover.verticalSpeed(body);
				SimulatedMover.hover(body);
				SimulatedMover.jetpack(body);
				SimulatedMover.lift(body);
				SimulatedMover.support(body);
				SimulatedMover.supportByWrite(body);
				SimulatedMover.brake(body);
				SimulatedMover.zipline(body);
				SimulatedMover.shove(body);
				SimulatedMover.hold(body);
				SimulatedMover.doubleJump(body);
				SimulatedMover.writeBack(body, body.getDeltaMovement().add(0.0, 0.01, 0.0));
			}
			SimulatedMover.sendMotion(bodies.server, new Vec3(0.1, 0.6, 0.1));
			bodies.tickServer();
			bodies.deliver(bodies.drain());
			bodies.twin.tick();
		}
		return ForeignMotion.stackWalks() - before;
	}

	/**
	 * At the end of a travel in the air, another mod's vertical set of every tick leaves vanilla's next velocity: there
	 * the travel's end changes it. In creative flight, in a glide, under Levitation and in water the travel's own velocity
	 * stands, and so it does on the floor under a push of every tick strong enough to lift the player.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void timeFlowForeignHoldEndsOnlyAFallInTheAir(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			arena.set(0, 0, 20, Blocks.WATER.defaultBlockState());
			arena.set(0, 1, 20, Blocks.WATER.defaultBlockState());
			Vec3 high = arena.start().add(0.0, 8.0, 0.0);
			List<String> faults = new ArrayList<>();
			double inTheAir = heldAtTravelsEnd(helper, high, true, body -> {}, SimulatedMover::hold);
			helper.assertTrue(Math.abs(inTheAir) > READ, "Fixture: in the air the travel's end left the set velocity, changed " + inTheAir);
			expectHeld(faults, "in creative flight", heldAtTravelsEnd(helper, high, true, body -> {
				body.getAbilities().mayfly = true;
				body.getAbilities().flying = true;
			}, SimulatedMover::hold));
			expectHeld(faults, "in a glide", heldAtTravelsEnd(helper, high, true, body -> {
				body.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
				body.startFallFlying();
			}, SimulatedMover::hold));
			expectHeld(faults, "under Levitation", heldAtTravelsEnd(helper, high, true,
					body -> body.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 200)), SimulatedMover::hold));
			expectHeld(faults, "in water", heldAtTravelsEnd(helper, arena.start().add(0.0, 0.0, 20.0), false,
					body -> helper.assertTrue(body.isInWater(), "Fixture: the player is not in the water"),
					SimulatedMover::hold));
			expectHeld(faults, "on the floor, lifted", heldAtTravelsEnd(helper, arena.start(), false,
					body -> helper.assertTrue(body.verticalCollisionBelow, "Fixture: the player is not on the floor"),
					SimulatedMover::lift));
			report(helper, faults);
		}
	}

	// A field player at 4 times after two ticks where it starts, put aloft at rest or left as it settled, then in its
	// state; the mover acts in two ticks with the vertical velocity stopped between, as a travel would change it, and a
	// travel that moves nothing ends. Returns how far the travel's end changed the vertical velocity.
	private static double heldAtTravelsEnd(GameTestHelper helper, Vec3 start, boolean aloft,
			Consumer<ServerPlayer> state, Consumer<ServerPlayer> mover) {
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, start)) {
			ServerPlayer player = bodies.server;
			bodies.setRate(4.0F);
			for (int tick = 0; tick < 2; tick++) {
				bodies.tickServer();
				bodies.drain();
			}
			if (aloft) {
				TimeFlowMovementModesGameTests.floating(player, start, 4.0F);
			}
			state.accept(player);
			for (int tick = 0; tick < 2; tick++) {
				ForeignMotion.beginTick(player);
				mover.accept(player);
				if (tick == 0) {
					// A write of what the velocity already is keeps the field's own: no set to hold.
					Vec3 motion = player.getDeltaMovement();
					player.setDeltaMovement(motion.x, 0.0, motion.z);
				}
			}
			double before = player.getDeltaMovement().y;
			ForeignMotion.enterTravel(player);
			ForeignMotion.exitTravel(player);
			return player.getDeltaMovement().y - before;
		}
	}

	private static void expectHeld(List<String> faults, String where, double change) {
		if (!(Math.abs(change) < READ)) {
			faults.add(where + " the travel's end changed the vertical velocity by " + change);
		}
	}

	// The player falling at FALL, kept in world units as the core keeps it, read by the probe.
	private static double readFalling(ServerPlayer player, DoubleSupplier probe) {
		player.setOnGround(false);
		player.setDeltaMovement(FALL);
		return probe.getAsDouble();
	}

	private static void expectKicks(List<String> faults, TimeFlowSyncedBodies bodies, String where, Runnable send,
			int expected) {
		bodies.drain();
		send.run();
		int wholes = wholeMotions(bodies.drain(), bodies.server.getId());
		if (wholes != expected) {
			faults.add(where + " another mod's kick was followed by " + wholes + " whole velocities, expected " + expected);
		}
	}

	private static void expectRead(List<String> faults, String where, double read, double expected) {
		if (!(Math.abs(read - expected) < READ)) {
			faults.add(where + " another mod read " + read + ", expected " + expected);
		}
	}

	// The largest distance between two paths at their whole film ticks
	private static double gap(Run a, Run b) {
		double gap = 0.0;
		for (int filmTick = 0; filmTick < a.film().length; filmTick++) {
			if (a.film()[filmTick] != null && b.film()[filmTick] != null) {
				gap = Math.max(gap, a.film()[filmTick].distanceTo(b.film()[filmTick]));
			}
		}
		return gap;
	}
}
