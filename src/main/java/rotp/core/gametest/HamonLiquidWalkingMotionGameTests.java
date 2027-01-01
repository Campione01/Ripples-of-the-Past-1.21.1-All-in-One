package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.core.api.control.LiquidWalkingProvider;
import rotp.core.api.control.LiquidWalkingProviders;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Hamon's Liquid Walking as it is played: both sides move their body by the game's own travel, with gravity, tick after
 * tick, and the server hears of the client's only what a client sends.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonLiquidWalkingMotionGameTests {
	private static final String BATCH = "hamon_liquid_walking_motion";
	private static final int POND_DEPTH_BLOCKS = 6;
	private static final int STILL_TICKS = 200;
	private static final double SURFACE_TOLERANCE = 1.0E-5;

	private HamonLiquidWalkingMotionGameTests() {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void standingStillStaysOnTheSurface(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
				player.landOn(surface);
				helper.assertTrue(player.paid == 50.0F, "The first contact cost " + player.paid);
				for (int tick = 1; tick <= STILL_TICKS; tick++) {
					player.tick();
					player.requireOn(surface, "standing still, tick " + tick);
					helper.assertTrue(player.paid == 1.0F, "Standing still cost " + player.paid + " in tick " + tick);
				}
			}
			for (float rate : new float[] { 0.25F, 4.0F }) {
				try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
					player.setRate(rate);
					player.landOn(surface);
					for (int tick = 1; tick <= STILL_TICKS; tick++) {
						player.tick();
						player.requireOn(surface, "standing still at x" + rate + ", tick " + tick);
					}
				}
			}
			// None, as just after learning, or gone by itself in about a second: the breath stability pays on.
			for (float energy : new float[] { 0.0F, 20.0F * HamonData.ENERGY_TICK_DOWN_AMOUNT }) {
				try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
					player.setEnergyOnce(energy);
					player.landOn(surface);
					for (int tick = 1; tick <= STILL_TICKS; tick++) {
						player.tick();
						player.requireOn(surface, "standing still with " + energy + " energy, tick " + tick);
					}
					helper.assertTrue(player.serverHamon.getEnergy() == 0.0F && player.serverHamon.getBreathStability() > 0.0F,
							"Fixture: energy " + player.serverHamon.getEnergy() + ", breath stability "
									+ player.serverHamon.getBreathStability());
				}
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void feetPressedIntoTheLiquidComeBackUp(GameTestHelper helper) {
		for (Block fluid : new Block[] { Blocks.WATER, Blocks.LAVA }) {
			try (Arena arena = new Arena(helper)) {
				double surface = pond(helper, arena, fluid);
				for (double depth : new double[] { 0.002, 0.02, 0.05 }) {
					try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
						player.landOn(surface);
						player.correct(depth);
						for (int tick = 1; tick <= 40; tick++) {
							player.tick();
							String when = "put " + depth + " into " + fluid + ", tick " + tick;
							if (tick > 2) {
								helper.assertTrue(player.client.onGround() && !player.client.isInFluidType()
										&& Math.abs(player.client.getY() - surface) < SURFACE_TOLERANCE,
										"The client did not come back up, " + when + ": " + player);
							}
							// Back at the place it sent last, a client sends it again only with the next reminder.
							if (tick > Both.SENT_EVERY_TICKS + 1) {
								player.requireOn(surface, when);
							}
						}
					}
					try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
						player.landOn(surface);
						player.correct(depth);
						player.setShift(true);
						player.pressDoubleShift();
						for (int tick = 1; tick <= 40; tick++) {
							player.tick();
							helper.assertTrue(player.client.getY() <= surface - depth,
									"The double press did not let the player down at once from " + depth + " in " + fluid
											+ ", tick " + tick + ": " + player);
						}
						helper.assertTrue(player.client.getY() < surface - 0.5,
								"The double press let the player down only to " + player);
					}
				}
			}
		}
		helper.succeed();
	}

	// A piston from above and a blow downwards meet the liquid as a floor: whoever stands on it stays there.
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void pushedDownOnTheLiquidOneStaysOnIt(GameTestHelper helper) {
		for (Block fluid : new Block[] { Blocks.WATER, Blocks.LAVA }) {
			try (Arena arena = new Arena(helper)) {
				double surface = pond(helper, arena, fluid);
				for (double speed : new double[] { 0.5, 1.2, 3.0 }) {
					try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
						player.landOn(surface);
						player.client.setDeltaMovement(0.0, -speed, 0.0);
						player.server.setDeltaMovement(0.0, -speed, 0.0);
						for (int tick = 1; tick <= 20; tick++) {
							player.tick();
							player.requireOn(surface, "struck down at " + speed + " on " + fluid + ", tick " + tick);
						}
					}
				}
				try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
					player.landOn(surface);
					ServerLevel level = helper.getLevel();
					BlockPos head = BlockPos.containing(player.server.getX(), player.server.getBoundingBox().maxY, player.server.getZ());
					BlockState moving = Blocks.MOVING_PISTON.defaultBlockState().setValue(MovingPistonBlock.FACING, Direction.DOWN);
					BlockPos inArena = head.subtract(arena.origin());
					arena.set(inArena.getX(), inArena.getY(), inArena.getZ(), moving);
					PistonMovingBlockEntity piston =
							new PistonMovingBlockEntity(head, moving, Blocks.STONE.defaultBlockState(), Direction.DOWN, true, false);
					level.setBlockEntity(piston);
					for (int tick = 1; tick <= 20; tick++) {
						if (tick <= 2) {
							PistonMovingBlockEntity.tick(level, head, moving, piston);
							// what a client's own moving piston calls for its player
							player.client.move(MoverType.PISTON, new Vec3(0.0, -0.51, 0.0));
						}
						player.tick();
						String when = "under a piston on " + fluid + ", tick " + tick;
						player.requireDry(when);
						helper.assertTrue(Math.abs(player.client.getY() - surface) < SURFACE_TOLERANCE
								&& Math.abs(player.server.getY() - surface) < SURFACE_TOLERANCE,
								"The piston pushed the player under, " + when + ": " + player);
						// A push leaves nobody "on ground" for the tick after it, on stone neither.
						if (tick > 3) {
							player.requireOn(surface, when);
						}
					}
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aRisingLevelLiftsWhoStandsOnIt(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			double low = level(helper, arena, 0, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3));
			try (Both player = new Both(helper, over(arena, low + 1.0), true)) {
				player.landOn(low);
				double high = level(helper, arena, 0, Blocks.WATER.defaultBlockState());
				for (int tick = 1; tick <= 40; tick++) {
					player.tick();
					if (tick > 2) {
						player.requireOn(high, "risen from " + low + ", tick " + tick);
					}
				}
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void steppingFromTheWaterIntoABoatEndsTheWalk(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
				player.landOn(surface);
				Boat boat = new Boat(helper.getLevel(), player.server.getX(), surface - 0.2, player.server.getZ());
				helper.assertTrue(helper.getLevel().addFreshEntity(boat) && player.server.startRiding(boat, true),
						"Fixture: could not board the boat");
				try {
					for (int tick = 1; tick <= 20; tick++) {
						player.tickServerRiding();
						helper.assertTrue(player.server.getY() < surface, "Fixture: the feet are not below the surface: " + player);
						helper.assertTrue(tick == 1 || player.paid == 0.0F,
								"In the boat the walk still cost " + player.paid + " in tick " + tick);
					}
				}
				finally {
					player.server.stopRiding();
					boat.discard();
				}
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void walkingSneakingAndJumpingStayAboveTheWater(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			for (float rate : new float[] { 1.0F, 0.25F }) {
				try (Both player = new Both(helper, over(arena, surface + 0.5), true)) {
					player.setRate(rate);
					player.landOn(surface);
					double from = player.client.getZ();
					double highest = surface;
					for (int tick = 0; tick < 50; tick++) {
						player.client.setSprinting(tick >= 20);
						player.client.zza = 1.0F;
						player.client.setJumping(tick >= 40);
						player.tick();
						player.requireDry("walking at x" + rate + ", tick " + tick);
						if (tick < 40) {
							player.requireOn(surface, "walking at x" + rate + ", tick " + tick);
						}
						highest = Math.max(highest, player.client.getY());
					}
					player.client.setSprinting(false);
					player.client.setJumping(false);
					player.client.zza = 0.0F;
					for (int tick = 0; tick < 80; tick++) {
						player.tick();
						highest = Math.max(highest, player.client.getY());
					}
					player.requireOn(surface, "landed after jumping at x" + rate);
					helper.assertTrue(highest > surface + 1.0, "Jumped only " + (highest - surface) + " off the water at x" + rate);
					helper.assertTrue(player.client.getZ() - from > 8.0 * rate,
							"Walked only " + (player.client.getZ() - from) + " blocks at x" + rate);
				}
			}
			try (Both player = new Both(helper, over(arena, surface + 0.5), true)) {
				player.landOn(surface);
				double from = player.client.getZ();
				player.setShift(true);
				for (int tick = 0; tick < 60; tick++) {
					player.client.zza = 0.3F;
					player.tick();
					player.requireOn(surface, "sneaking, tick " + tick);
				}
				helper.assertTrue(player.client.getZ() - from > 1.0,
						"Sneaked only " + (player.client.getZ() - from) + " blocks on the water");
			}
			helper.succeed();
		}
	}

	// Stone level with the water's block, a still pool, seven falling levels of running water, dry ground: there and back.
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void theShoreAndRunningWaterCarryToo(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			for (int z = -1; z <= 19; z++) {
				var state = z <= 4 ? Blocks.STONE.defaultBlockState()
						: z <= 9 ? Blocks.WATER.defaultBlockState()
						: z <= 16 ? Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, z - 9)
						: Blocks.AIR.defaultBlockState();
				for (int x = -1; x <= 1; x++) {
					arena.set(x, 0, z, state);
				}
			}
			Vec3 shore = arena.start().add(0.0, 1.0, 2.0);
			try (Both player = new Both(helper, shore, true)) {
				for (int tick = 0; tick < 160 && player.client.getZ() < shore.z + 17.0; tick++) {
					player.client.zza = 1.0F;
					player.tick();
					player.requireDry("down the stream, tick " + tick);
				}
				helper.assertTrue(player.client.getZ() >= shore.z + 17.0
						&& Math.abs(player.client.getY() - arena.start().y) < SURFACE_TOLERANCE,
						"Did not come down the stream to the dry ground: " + player);
				player.client.setYRot(180.0F);
				for (int tick = 0; tick < 160 && player.client.getZ() > shore.z; tick++) {
					player.client.zza = 1.0F;
					player.tick();
					player.requireDry("up the stream, tick " + tick);
				}
				helper.assertTrue(player.client.getZ() <= shore.z
						&& Math.abs(player.client.getY() - shore.y) < SURFACE_TOLERANCE,
						"Did not come up the stream to the shore: " + player);
			}
			helper.succeed();
		}
	}

	// The Waves mod adds to the velocity of whoever its wave meets, sideways and up, every fourth tick; its strongest
	// wave, in a thunderstorm, by these. At twenty times its force the push lifts the walker off the surface.
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aWavePassingThroughLeavesOneOnTheSurface(GameTestHelper helper) {
		Vec3 push = new Vec3(0.0, 0.024, 0.0132);
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			for (double force : new double[] { 1.0, 20.0 }) {
				try (Both player = new Both(helper, over(arena, surface + 0.5), true)) {
					player.landOn(surface);
					double start = player.client.getZ();
					double highest = surface;
					for (int tick = 0; tick < 80; tick++) {
						// The wave lies just over the surface: whoever it has thrown up is out of its reach.
						if (tick < 40 && tick % 4 == 0 && player.client.getY() < surface + 0.6) {
							player.client.setDeltaMovement(player.client.getDeltaMovement().add(push.scale(force)));
							player.server.setDeltaMovement(player.server.getDeltaMovement().add(push.scale(force)));
						}
						player.tick();
						String when = "in a wave of force " + force + ", tick " + tick;
						player.requireDry(when);
						helper.assertTrue(player.client.getY() > surface - SURFACE_TOLERANCE, "Under the surface " + when + ": " + player);
						highest = Math.max(highest, player.client.getY());
						if (force == 1.0 || tick >= 60) {
							player.requireOn(surface, when);
						}
					}
					helper.assertTrue(player.client.getZ() > start, "Fixture: the wave did not carry the player on: " + player);
					helper.assertTrue(force == 1.0 || highest > surface + 0.3, "Fixture: the wave lifted the player only "
							+ (highest - surface));
				}
			}
			helper.succeed();
		}
	}

	// Three falls of one block, laid as a spring's water runs down them: seven blocks thinning out, the last one over the edge.
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void waterRunningDownStepsIsWalkedDownAndUp(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			int falls = 3;
			int run = 7;
			for (int step = 0; step <= falls; step++) {
				int y = falls - step;
				for (int part = 0; part <= run; part++) {
					int z = step * run + part;
					boolean overTheEdge = part == run;
					if (z >= Arena.LENGTH) {
						continue;
					}
					// 0 a spring, 1 to 7 thinner and thinner, 8 falling
					int waterLevel = part == 0 && step > 0 ? 8 : part;
					for (int x = -1; x <= 1; x++) {
						arena.set(x, y, z, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, waterLevel));
						if (!overTheEdge && y > 0) {
							arena.set(x, y - 1, z, Blocks.STONE.defaultBlockState());
						}
					}
				}
			}
			double top = surfaceOf(helper, arena.origin().offset(0, falls, 1));
			double bottom = surfaceOf(helper, arena.origin().offset(0, 0, falls * run + 4));
			for (float rate : new float[] { 1.0F, 0.25F }) {
				for (boolean sprinting : new boolean[] { false, true }) {
					String how = (sprinting ? "sprinting" : "walking") + " at x" + rate;
					try (Both player = new Both(helper, over(arena, top + 0.5), true)) {
						player.setRate(rate);
						player.landOn(top);
						double start = player.client.getZ();
						double end = arena.start().z + falls * run + 4.0;
						int ticks = (int) (200 / rate);
						for (int tick = 0; tick < ticks && player.client.getZ() < end; tick++) {
							player.client.setSprinting(sprinting);
							player.client.zza = 1.0F;
							player.tick();
							player.requireDry(how + " down, tick " + tick);
						}
						helper.assertTrue(player.client.getZ() >= end && Math.abs(player.client.getY() - bottom) < 0.25,
								"Did not come down " + how + ": " + player);
						player.client.setYRot(180.0F);
						for (int tick = 0; tick < ticks && player.client.getZ() > start; tick++) {
							player.client.setSprinting(sprinting);
							player.client.zza = 1.0F;
							player.tick();
							player.requireDry(how + " up, tick " + tick);
						}
						helper.assertTrue(player.client.getZ() <= start && player.client.getY() > top - SURFACE_TOLERANCE,
								"Did not come up " + how + ": " + player);
					}
				}
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aDiverSwimsAsEverybodyAndStandsAgainOnTop(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			for (float rate : new float[] { 1.0F, 0.25F }) {
				try (Both skilled = new Both(helper, over(arena, surface - 3.5), true);
						Both plain = new Both(helper, over(arena, surface - 3.5), false)) {
					skilled.setRate(rate);
					plain.setRate(rate);
					boolean under = true;
					int ticks = (int) (100 / rate);
					for (int tick = 0; tick < ticks && under; tick++) {
						skilled.client.setJumping(tick >= ticks / 3);
						plain.client.setJumping(tick >= ticks / 3);
						skilled.tick();
						plain.tick();
						under = plain.client.isInWater();
						helper.assertTrue(!under || skilled.client.position().equals(plain.client.position())
								&& skilled.server.position().equals(plain.server.position()),
								"Under water at x" + rate + ", tick " + tick + ": with the skill " + skilled
										+ ", without it " + plain);
					}
					helper.assertTrue(!under, "Fixture: nobody came up at x" + rate + ": " + plain);
					skilled.client.setJumping(false);
					skilled.landOn(surface);
					for (int tick = 0; tick < 40; tick++) {
						skilled.tick();
						skilled.requireOn(surface, "come up from below at x" + rate + ", tick " + tick);
					}
				}
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aDoubleShiftLetsOneDownAndTheReleaseUpAgain(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			try (Both player = new Both(helper, over(arena, surface + 0.5), true)) {
				player.landOn(surface);
				player.setShift(true);
				player.pressDoubleShift();
				for (int tick = 0; tick < 40; tick++) {
					player.tick();
				}
				helper.assertTrue(player.client.isInWater() && player.client.getY() < surface - 0.5,
						"The double press did not let the player down: " + player);
				player.setShift(false);
				double deepest = player.client.getY();
				for (int tick = 0; tick < 20; tick++) {
					player.tick();
				}
				helper.assertTrue(player.client.isInWater() && player.client.getY() > deepest - 1.0,
						"Released under water, the player fell on: " + player);
				for (int tick = 0; tick < 60 && player.client.isInWater(); tick++) {
					player.client.setJumping(true);
					player.tick();
				}
				player.client.setJumping(false);
				player.landOn(surface);
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aFallFromHighEndsOnTheSurface(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			// Parts of a block, since a fast fall's last step ends anywhere in the pond.
			for (double part = 0.0; part < 1.0; part += 0.125) {
				try (Both player = new Both(helper, over(arena, surface + 20.0 + part), true)) {
					for (int tick = 0; tick < 80; tick++) {
						player.tick();
						player.requireDry("falling from " + (20.0 + part) + ", tick " + tick);
					}
					player.requireOn(surface, "fallen from " + (20.0 + part));
				}
			}
			try (Both plain = new Both(helper, over(arena, surface + 20.0), false);
					Both burning = new Both(helper, over(arena, surface + 20.0), true)) {
				burning.server.setRemainingFireTicks(400);
				burning.client.setRemainingFireTicks(400);
				boolean plunged = false;
				for (int tick = 0; tick < 80; tick++) {
					plain.tick();
					burning.tick();
					plunged |= plain.client.isInWater();
					helper.assertTrue(burning.client.position().equals(plain.client.position()),
							"Falling in, tick " + tick + ": burning " + burning + ", without the skill " + plain);
				}
				helper.assertTrue(plunged, "Fixture: the fall without the skill did not reach the water");
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void lavaCarriesToo(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.LAVA);
			try (Both player = new Both(helper, over(arena, surface + 1.0), true)) {
				player.landOn(surface);
				for (int tick = 0; tick < 60; tick++) {
					player.client.zza = tick < 30 ? 1.0F : 0.0F;
					player.tick();
					player.requireOn(surface, "on lava, tick " + tick);
				}
			}
			try (Both skilled = new Both(helper, over(arena, surface - 3.5), true);
					Both plain = new Both(helper, over(arena, surface - 3.5), false)) {
				for (int tick = 0; tick < 60; tick++) {
					skilled.client.setJumping(tick >= 20);
					plain.client.setJumping(tick >= 20);
					skilled.tick();
					plain.tick();
					helper.assertTrue(skilled.client.position().equals(plain.client.position()),
							"In lava, tick " + tick + ": with the skill " + skilled + ", without it " + plain);
				}
			}
			helper.succeed();
		}
	}

	// An add-on's walker, who needs no Hamon: here whoever bears the tag and sprints.
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void anAddonsProviderCarriesOnBothSidesAndIsToldOnceATick(GameTestHelper helper) {
		TaggedRunners runners = TaggedRunners.registered();
		for (Block fluid : new Block[] { Blocks.WATER, Blocks.LAVA }) {
			try (Arena arena = new Arena(helper)) {
				double surface = pond(helper, arena, fluid);
				try (Both player = new Both(helper, over(arena, surface + 0.5), false)) {
					player.tagAndSprint();
					player.landOn(surface);
					double from = player.client.getZ();
					for (int tick = 1; tick <= 40; tick++) {
						player.client.zza = 1.0F;
						int told = runners.told(player.server);
						player.tick();
						player.requireOn(surface, "running on " + fluid + ", tick " + tick);
						helper.assertTrue(runners.told(player.server) == told + 1,
								"The provider was told " + (runners.told(player.server) - told) + " times in tick " + tick);
					}
					helper.assertTrue(player.client.getZ() - from > 8.0, "Ran only " + (player.client.getZ() - from) + " blocks");
					player.client.zza = 0.0F;

					player.correct(0.02);
					for (int tick = 1; tick <= 40; tick++) {
						player.tick();
						if (tick > Both.SENT_EVERY_TICKS + 1) {
							player.requireOn(surface, "put 0.02 into " + fluid + ", tick " + tick);
						}
					}

					player.client.setSprinting(false);
					player.server.setSprinting(false);
					int told = runners.told(player.server);
					for (int tick = 0; tick < 20; tick++) {
						player.tick();
					}
					helper.assertTrue(player.client.isInFluidType() && player.server.isInFluidType()
							&& player.client.getY() < surface - 0.3 && runners.told(player.server) == told,
							"No longer carried by " + fluid + ", the player did not sink: " + player);
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void whoeverHasHamonsLiquidWalkingPaysThatAlone(GameTestHelper helper) {
		TaggedRunners runners = TaggedRunners.registered();
		try (Arena arena = new Arena(helper)) {
			double surface = pond(helper, arena, Blocks.WATER);
			try (Both player = new Both(helper, over(arena, surface + 0.5), true)) {
				player.tagAndSprint();
				player.landOn(surface);
				for (int tick = 1; tick <= 20; tick++) {
					player.tick();
					player.requireOn(surface, "with both, tick " + tick);
					helper.assertTrue(player.paid == 1.0F && runners.told(player.server) == 0,
							"With both, Hamon paid " + player.paid + " and the provider was told "
									+ runners.told(player.server) + " times");
				}
				player.setEnergyOnce(0.0F);
				player.serverHamon.setBreathStability(0.0F);
				player.server.tickCount++;
				helper.assertTrue(player.server.canStandOnFluid(Blocks.WATER.defaultBlockState().getFluidState()),
						"Without the breath for Hamon's the provider did not carry");
				// A server player moves twice in one tick, by its own and by the client's packet; the energy may come back between.
				player.server.move(MoverType.SELF, new Vec3(0.0, -0.05, 0.0));
				helper.assertTrue(runners.told(player.server) == 1, "Fixture: the provider was not told of the first move");
				Both.refill(player.serverHamon);
				player.server.move(MoverType.SELF, new Vec3(0.0, -0.05, 0.0));
				helper.assertTrue(player.server.onGround() && Math.abs(player.server.getY() - surface) < SURFACE_TOLERANCE
						&& runners.told(player.server) == 1
						&& player.serverHamon.getEnergy() == player.serverHamon.getMaxEnergy(),
						"In the tick the provider had paid for, Hamon took "
								+ (player.serverHamon.getMaxEnergy() - player.serverHamon.getEnergy()) + " too: " + player);
			}
			// Hamon's answer for somebody burning is no, and the provider does not turn it into a yes.
			try (Both burning = new Both(helper, over(arena, surface + 0.5), true)) {
				burning.tagAndSprint();
				burning.server.setRemainingFireTicks(400);
				burning.client.setRemainingFireTicks(400);
				boolean plunged = false;
				for (int tick = 0; tick < 20; tick++) {
					burning.tick();
					plunged |= burning.client.isInWater();
				}
				helper.assertTrue(plunged && runners.told(burning.server) == 0, "Burning, the player did not go in: " + burning);
			}
			helper.succeed();
		}
	}

	/** The provider of the two scenes above, registered once for the run. */
	private static final class TaggedRunners implements LiquidWalkingProvider {
		private static final String TAG = "jojo_ripples.gametest.liquid_runner";
		@Nullable private static TaggedRunners registered;

		private final Map<LivingEntity, Integer> told = new WeakHashMap<>();

		static TaggedRunners registered() {
			if (registered == null) {
				registered = new TaggedRunners();
				LiquidWalkingProviders.register(JojoMod.resLoc("gametest_liquid_runner"), registered);
			}
			return registered;
		}

		int told(LivingEntity entity) {
			return told.getOrDefault(entity, 0);
		}

		@Override
		public boolean carries(LivingEntity entity, FluidState fluid) {
			return entity.isSprinting() && entity.getTags().contains(TAG);
		}

		@Override
		public void onCarried(LivingEntity entity, FluidState fluid) {
			told.merge(entity, 1, Integer::sum);
		}
	}

	/** Fills the corridor above its floor and returns the height of the surface. */
	private static double pond(GameTestHelper helper, Arena arena, Block fluid) {
		arena.floor().fill(fluid, POND_DEPTH_BLOCKS);
		return surfaceOf(helper, arena.origin().above(POND_DEPTH_BLOCKS - 1));
	}

	/** Lays this state over the whole corridor at one height and returns the height of its surface. */
	private static double level(GameTestHelper helper, Arena arena, int y, BlockState fluid) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= Arena.LENGTH; z++) {
				arena.set(x, y, z, fluid);
			}
		}
		return surfaceOf(helper, arena.origin().above(y));
	}

	private static double surfaceOf(GameTestHelper helper, BlockPos fluid) {
		return fluid.getY() + helper.getLevel().getFluidState(fluid).getHeight(helper.getLevel(), fluid);
	}

	private static Vec3 over(Arena arena, double y) {
		return new Vec3(arena.start().x, y, arena.start().z + 1.0);
	}

	/**
	 * A player on both sides. The server's is ticked as its level and its connection tick it; the client's place goes to
	 * the server as LocalPlayer.sendPosition sends it: when it changed, and else only every 20th tick.
	 */
	private static final class Both implements AutoCloseable {
		private static final double SENT_CHANGE_BLOCKS = 2.0E-4;
		private static final int SENT_EVERY_TICKS = 20;

		final GameTestHelper helper;
		final TimeFlowSyncedBodies bodies;
		final ServerPlayer server;
		final Player client;
		/** What the server took in the last tick, in Hamon energy. */
		float paid;
		@Nullable private final HamonData serverHamon;
		@Nullable private final HamonData clientHamon;
		private final PlayerTeam apart;
		private Vec3 sentPlace;
		private boolean sentOnGround;
		private int sinceSent;
		private boolean refilled = true;

		Both(GameTestHelper helper, Vec3 start, boolean liquidWalking) {
			this.helper = helper;
			bodies = new TimeFlowSyncedBodies(helper, start);
			server = bodies.server;
			client = bodies.twin;
			// In one level the two bodies would push each other: a walker would be shoved on by the server's, a tick behind.
			apart = server.getScoreboard().addPlayerTeam(client.getScoreboardName() + server.getId());
			apart.setCollisionRule(Team.CollisionRule.NEVER);
			server.getScoreboard().addPlayerToTeam(client.getScoreboardName(), apart);
			sentPlace = start;
			serverHamon = liquidWalking ? grantLiquidWalking(server) : null;
			clientHamon = liquidWalking ? grantLiquidWalking(client) : null;
		}

		private HamonData grantLiquidWalking(Player body) {
			PowerClass.PLAYER_POWER.attachGet(body).setPowerType(ModPlayerPowers.HAMON.get());
			HamonData hamon = PlayerPower.getPowerData(body, ModPlayerPowers.HAMON).orElseThrow();
			helper.assertTrue(hamon.learnSkill(ModHamonSkills.LIQUID_WALKING.get()), "Fixture: could not learn Liquid Walking");
			refill(hamon);
			return hamon;
		}

		private static void refill(HamonData hamon) {
			hamon.setBreathStability(hamon.getMaxBreathStability());
			hamon.setEnergy(hamon.getMaxEnergy());
		}

		/** Leaves both sides this much energy, which is not filled up again. */
		void setEnergyOnce(float energy) {
			refilled = false;
			serverHamon.setEnergy(energy);
			clientHamon.setEnergy(energy);
		}

		void setRate(float rate) {
			bodies.setRate(rate);
			TimeFlowPlayerActions.updateMotionAttributes(server, TimeFlowPlayerActions.motionRate(server));
			bodies.deliver(bodies.drain());
		}

		void setShift(boolean held) {
			client.setShiftKeyDown(held);
			server.setShiftKeyDown(held);
		}

		void tagAndSprint() {
			for (Player body : new Player[] { client, server }) {
				body.addTag(TaggedRunners.TAG);
				body.setSprinting(true);
			}
		}

		void pressDoubleShift() {
			clientHamon.setDoubleShiftPress(client);
			serverHamon.setDoubleShiftPress(server);
		}

		/** The server puts the player this deep into the liquid, and the client takes it as ClientPacketListener does. */
		void correct(double depth) {
			server.connection.teleport(server.getX(), server.getY() - depth, server.getZ(), server.getYRot(), server.getXRot());
			for (Packet<?> packet : bodies.drain()) {
				if (packet instanceof ClientboundPlayerPositionPacket place) {
					client.setPos(place.getX(), place.getY(), place.getZ());
					client.setDeltaMovement(Vec3.ZERO);
					server.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(place.getId()));
					server.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(client.getX(), client.getY(),
							client.getZ(), client.getYRot(), client.getXRot(), false));
				}
			}
			fromServer();
		}

		/** A tick of the server's player in a vehicle, as its level and its connection tick a passenger. */
		void tickServerRiding() {
			server.tickCount++;
			server.rideTick();
			EventHandler.onEntityTicked(server);
			refill(serverHamon);
			server.connection.tick();
			bodies.drain();
			paid = serverHamon.getMaxEnergy() - serverHamon.getEnergy();
		}

		void tick() {
			server.tickCount++;
			server.tick();
			EventHandler.onEntityTicked(server);
			if (serverHamon != null && refilled) {
				refill(serverHamon);
			}
			server.connection.tick();
			fromServer();

			client.tickCount++;
			client.tick();
			EventHandler.onEntityTicked(client);
			if (clientHamon != null && refilled) {
				refill(clientHamon);
			}
			sendPlace();
			fromServer();
			paid = serverHamon != null ? serverHamon.getMaxEnergy() - serverHamon.getEnergy() : 0.0F;
		}

		private void sendPlace() {
			sinceSent++;
			Vec3 place = client.position();
			if (place.distanceToSqr(sentPlace) > SENT_CHANGE_BLOCKS * SENT_CHANGE_BLOCKS || sinceSent >= SENT_EVERY_TICKS) {
				server.connection.handleMovePlayer(
						new ServerboundMovePlayerPacket.Pos(place.x, place.y, place.z, client.onGround()));
				sentPlace = place;
				sinceSent = 0;
			}
			else if (sentOnGround != client.onGround()) {
				server.connection.handleMovePlayer(new ServerboundMovePlayerPacket.StatusOnly(client.onGround()));
			}
			sentOnGround = client.onGround();
		}

		private void fromServer() {
			List<Packet<?>> packets = new ArrayList<>(bodies.drain());
			helper.assertTrue(packets.stream().noneMatch(ClientboundPlayerPositionPacket.class::isInstance),
					"The server sent the player back: " + this);
			bodies.deliver(packets);
		}

		/** Ticks until the client's body rests on the surface. */
		void landOn(double surface) {
			for (int tick = 0; tick < 100 && !(client.onGround() && Math.abs(client.getY() - surface) < SURFACE_TOLERANCE); tick++) {
				tick();
				requireDry("landing, tick " + tick);
			}
			requireOn(surface, "landing");
		}

		void requireOn(double surface, String when) {
			helper.assertTrue(client.onGround() && server.onGround()
					&& Math.abs(client.getY() - surface) < SURFACE_TOLERANCE
					&& Math.abs(server.getY() - surface) < SURFACE_TOLERANCE,
					"Not on the surface at " + surface + ", " + when + ": " + this);
			requireDry(when);
		}

		void requireDry(String when) {
			helper.assertTrue(!client.isInFluidType() && !server.isInFluidType(), "In the liquid, " + when + ": " + this);
		}

		@Override
		public String toString() {
			return "[client " + client.position() + " moving " + client.getDeltaMovement() + (client.onGround() ? " on ground" : "")
					+ (client.isInWater() ? " in water" : "") + "; server " + server.position()
					+ (server.onGround() ? " on ground" : "") + (server.isInWater() ? " in water" : "") + "; paid " + paid + "]";
		}

		@Override
		public void close() {
			server.getScoreboard().removePlayerTeam(apart);
			bodies.close();
		}
	}
}
