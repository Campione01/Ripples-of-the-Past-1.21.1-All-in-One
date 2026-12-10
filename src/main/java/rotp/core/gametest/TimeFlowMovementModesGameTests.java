package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.gravity.DirectionalGravityTransforms;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.network.s2c.EntitySyncMotionBypassingPacket;
import rotp.core.subsystems.directional_gravity.DirectionalGravityRuntime;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * Each way a player moves itself, in a time-flow field at 4, 2, 1/2 and 1/4 times, against vanilla's film: the
 * server's player and the body a client would move run each course side by side and must stay together, and the
 * server's player must be where vanilla's is at the same film tick, or, after a launch, rise as high.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowMovementModesGameTests {
	private static final String BATCH = "time_flow_movement_modes";
	static final float[] RATES = { 4.0F, 2.0F, 0.5F, 0.25F };
	private static final double EXACT = 1.0E-9;
	// A glide replays vanilla's ticks, so it meets vanilla's at each film tick up to rounding.
	private static final double GLIDE = 1.0E-6;
	// Sneaking at an edge, vanilla backs a move off 0.05 at a time, so a part of a tick stops up to that short of it.
	private static final double BACK_OFF = 0.05;
	// Vanilla's tracked motion packet keeps a velocity to 1/8000 of a block a tick, the explosion packet to a float.
	private static final double PACKET = 0.002;
	private static final Vec3 TWIN = new Vec3(0.0, 0.0, 14.0);
	private static final int ROCKET_LIFETIME = 1_000;
	// Made in Heaven's top speed: a knock-up there passes what vanilla's motion packet holds.
	private static final float FAST = 20.0F;
	// The film tick a flight after a packet is followed to: a whole tick at 4 and at 20 times.
	private static final int FLIGHT = 20;
	private static final ResourceLocation FLIGHT_GRAVITY = JojoMod.resLoc("time_flow_flight_gravity");

	private TimeFlowMovementModesGameTests() {}

	@FunctionalInterface
	interface Place {
		void place(Player body, Vec3 origin, float rate);
	}

	/** What happens once the field holds, before the course's first tick; it returns what runs before each tick. */
	@FunctionalInterface
	interface Start {
		Runnable begin(GameTestHelper helper, TimeFlowSyncedBodies bodies);
	}

	@FunctionalInterface
	interface Steer {
		void steer(Player body, float filmTick);
	}

	static final class Course {
		final String name;
		final Vec3 origin;
		int filmTicks = 16;
		boolean settle;
		Place place = TimeFlowMovementModesGameTests::stand;
		Start start = (helper, bodies) -> () -> {};
		Steer steer = (body, filmTick) -> {};
		double parity = EXACT;
		double across = Double.NaN;
		double up = Double.NaN;
		double apex = Double.NaN;
		int steadyFrom = -1;
		double steady = Double.NaN;
		boolean untilLanding;

		Course(String name, Vec3 origin) {
			this.name = name;
			this.origin = origin;
		}

		Course ticks(int filmTicks) {
			this.filmTicks = filmTicks;
			return this;
		}

		Course settled() {
			settle = true;
			return this;
		}

		Course place(Place place) {
			this.place = place;
			return this;
		}

		Course start(Start start) {
			this.start = start;
			return this;
		}

		Course steer(Steer steer) {
			this.steer = steer;
			return this;
		}

		Course parity(double parity) {
			this.parity = parity;
			return this;
		}

		/** The most the path may leave vanilla's at a film tick: across, and up or down. NaN: not compared. */
		Course film(double across, double up) {
			this.across = across;
			this.up = up;
			return this;
		}

		/** The most the highest point may miss vanilla's. */
		Course apex(double apex) {
			this.apex = apex;
			return this;
		}

		/**
		 * From this film tick to the last, the way moved may differ from vanilla's by this share of it: a steady speed
		 * the rate's integrator reaches only after its own transient.
		 */
		Course steady(int from, double share) {
			this.steadyFrom = from;
			this.steady = share;
			return this;
		}

		/**
		 * The path is compared while vanilla's is surely in the air: a field's vertical integrator lands within a tick of
		 * the film's, and the ground's friction then takes over from the air's.
		 */
		Course untilLanding() {
			this.untilLanding = true;
			return this;
		}
	}

	/**
	 * The server player's path from its start: where it was at each whole film tick, its highest and lowest points, how
	 * many ticks it ended spinning a Riptide attack and the first tick it ended on the ground (-1: none).
	 */
	record Run(Vec3[] film, double apex, double lowest, int spinning, int landed) {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowCreativeFlightFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			Vec3 high = arena.start().add(0.0, 40.0, 0.0);
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("flying forward", high).place(TimeFlowMovementModesGameTests::flying)
					.steer((body, tick) -> body.zza = 1.0F).film(0.01, EXACT), faults);
			assertCourse(helper, new Course("sprint-flying forward", high).place(TimeFlowMovementModesGameTests::flying)
					.steer((body, tick) -> {
						body.setSprinting(true);
						body.zza = 1.0F;
					}).film(0.02, EXACT), faults);
			assertCourse(helper, new Course("climbing in flight", high).place(TimeFlowMovementModesGameTests::flying)
					.steer((body, tick) -> flightInput(body, 1)).film(EXACT, 0.01), faults);
			assertCourse(helper, new Course("descending in flight while flying forward", high)
					.place(TimeFlowMovementModesGameTests::flying).steer((body, tick) -> {
						body.zza = 1.0F;
						flightInput(body, -1);
					}).film(0.01, 0.01), faults);
			assertCourse(helper, new Course("climbing in flight, then letting go", high)
					.place(TimeFlowMovementModesGameTests::flying)
					.steer((body, tick) -> flightInput(body, tick < 8.0F ? 1 : 0)).film(EXACT, 0.01), faults);
			report(helper, faults);
		}
	}

	/**
	 * Under a turned gravity creative flight climbs along the player's own up, at each rate as vanilla's does under the
	 * same gravity, whichever of the two wrappers of LocalPlayer.aiStep's call runs outside the other.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowCreativeFlightUnderATurnedGravityFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			Vec3 high = arena.start().add(0.0, 40.0, 0.0);
			List<String> faults = new ArrayList<>();
			for (Direction gravity : new Direction[] { Direction.UP, Direction.EAST }) {
				for (boolean gravityOutside : new boolean[] { true, false }) {
					Run vanilla = assertCourse(helper, new Course("climbing in flight under gravity " + gravity + ", its wrapper "
							+ (gravityOutside ? "outside" : "inside"), high).place(flyingUnder(gravity))
							.steer((body, tick) -> flightInput(body, 1, gravityOutside)).film(0.01, 0.01), faults);
					Vec3 up = DirectionalGravityTransforms.toWorld(gravity, new Vec3(0.0, 1.0, 0.0));
					helper.assertTrue(vanilla.film()[16].dot(up) > 1.0, "Fixture: under gravity " + gravity
							+ " vanilla's flight did not climb along the player's up: " + vanilla.film()[16]);
				}
			}
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowElytraGlideFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			Vec3 high = arena.start().add(0.0, 72.0, 0.0);
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("gliding level", high).place(gliding(0.0F, new Vec3(0.0, 0.0, 0.8)))
					.film(GLIDE, GLIDE), faults);
			assertCourse(helper, new Course("diving", high).place(gliding(45.0F, new Vec3(0.0, 0.0, 0.5)))
					.film(GLIDE, GLIDE), faults);
			assertCourse(helper, new Course("pulling up out of a dive", high)
					.place(gliding(-20.0F, new Vec3(0.0, -0.8, 1.4))).film(GLIDE, GLIDE), faults);
			assertCourse(helper, new Course("turning in a glide", high).place(gliding(10.0F, new Vec3(0.0, 0.0, 0.8)))
					.steer((body, tick) -> body.setYRot(tick < 8.0F ? 0.0F : 70.0F)).film(GLIDE, GLIDE), faults);
			assertCourse(helper, new Course("boosted by a firework rocket", high)
					.place(gliding(-10.0F, new Vec3(0.0, 0.0, 0.6))).start((test, bodies) -> {
						FireworkRocketEntity serverRocket = rocket(bodies.server);
						FireworkRocketEntity twinRocket = rocket(bodies.twin);
						return () -> {
							serverRocket.tick();
							twinRocket.tick();
						};
					}).film(GLIDE, GLIDE), faults);
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowLaunchesRiseAsHighAsVanilla(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor().fill(Blocks.WATER, 1);
			List<String> faults = new ArrayList<>();
			Course riptide = new Course("a Riptide launch", arena.start()).ticks(24).settled().place((body, origin, rate) -> {
				stand(body, origin, rate);
				body.setXRot(-50.0F);
				ItemStack trident = new ItemStack(Items.TRIDENT);
				trident.enchant(body.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
						.getOrThrow(Enchantments.RIPTIDE), 1);
				body.setItemInHand(InteractionHand.MAIN_HAND, trident);
			}).start((test, bodies) -> {
				launchRiptide(test, bodies.server);
				launchRiptide(test, bodies.twin);
				return () -> {};
			}).film(0.02, Double.NaN).apex(0.015);
			Run vanilla = assertCourse(helper, riptide, faults);
			helper.assertTrue(vanilla.spinning() == 19, "Fixture: the vanilla Riptide spin lasted " + vanilla.spinning());
			for (float rate : RATES) {
				int spinning = run(helper, riptide, rate).spinning();
				int expected = (int) Math.ceil(20.0F / rate) - 1;
				if (spinning != expected) {
					faults.add("the Riptide spin at x" + rate + " lasted " + spinning + " ticks, film " + expected);
				}
			}
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowHitsAndBlastsLiftAsHighAsVanilla(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			assertLanding(helper, new Course("knocked back off the ground", arena.start()).ticks(24).settled()
					.untilLanding().start((test, bodies) -> {
				bodies.server.knockback(0.4, 0.0, -1.0);
				// A bare knockback skips the damage path that marks a player's velocity for self-sync.
				bodies.server.hurtMarked = true;
				deliverTrackedMotion(test, bodies);
				return () -> {};
			}).parity(PACKET).film(0.01, Double.NaN).apex(0.015), faults);
			assertLanding(helper, new Course("thrown by a blast", arena.start()).ticks(24).settled().untilLanding()
					.start((test, bodies) -> {
				explode(test, bodies);
				return () -> {};
			}).parity(PACKET).film(0.01, Double.NaN).apex(0.015), faults);
			assertLanding(helper, new Course("thrown by one of the core's blasts", arena.start()).ticks(24).settled()
					.untilLanding().start((test, bodies) -> {
				coreBlast(test, bodies);
				return () -> {};
			}).parity(PACKET).film(0.01, Double.NaN).apex(0.015), faults);
			assertLanding(helper, new Course("jumping", arena.start()).ticks(24).settled().untilLanding()
					.steer((body, tick) -> body.setJumping(tick == 0.0F)).film(0.01, Double.NaN).apex(0.015), faults);
			report(helper, faults);
		}
	}

	/**
	 * At 20 times a fall kept in world units passes the 3.9 blocks a tick vanilla's motion packet holds. Knocked back in
	 * the air, the client takes the velocity whole, as the server's player has it, from the entity tracker's packet and
	 * from one sent straight to the player, as an attack or a mace sends it.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void timeFlowFastFallKnockedBackReachesTheClientWhole(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			for (boolean tracked : new boolean[] { true, false }) {
				try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
					bodies.setRate(FAST);
					TimeFlowPlayerActions.updateMotionAttributes(bodies.server, TimeFlowPlayerActions.motionRate(bodies.server));
					bodies.deliver(bodies.drain());
					stand(bodies.server, arena.start(), FAST);
					stand(bodies.twin, arena.start().add(TWIN), FAST);
					for (int tick = 0; tick < 2; tick++) {
						tick(bodies);
					}
					// Falling as from 20 vanilla ticks of a fall: off the ground a knockback keeps the vertical velocity.
					for (Player body : List.of(bodies.server, bodies.twin)) {
						body.setOnGround(false);
						body.setDeltaMovement(0.0, -8.0, 0.0);
					}
					bodies.server.knockback(0.4, 0.0, -1.0);
					Vec3 knocked = bodies.server.getDeltaMovement();
					helper.assertTrue(knocked.y < -3.9, "Fixture: the fall at x" + FAST + " is within the packet: " + knocked);
					String path = tracked ? "the entity tracker" : "a packet of its own";
					if (tracked) {
						bodies.server.hurtMarked = true;
						deliverTrackedMotion(helper, bodies);
					}
					else {
						// Another entity's velocity sent to the player is that entity's alone.
						bodies.server.connection.send(new ClientboundSetEntityMotionPacket(bodies.twin));
						if (bodies.drain().stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket)) {
							faults.add("another entity's velocity sent the player its own whole");
						}
						bodies.server.connection.send(new ClientboundSetEntityMotionPacket(bodies.server));
						deliverMotion(helper, bodies, bodies.drain());
					}
					Vec3 taken = bodies.twin.getDeltaMovement();
					JojoMod.LOGGER.info(String.format(Locale.ROOT, "[movement-modes] a fall knocked back at x%s through %s: "
							+ "server %s, client %s", FAST, path, knocked, taken));
					if (taken.distanceTo(knocked) > EXACT) {
						faults.add("through " + path + " the client took " + taken + " of the server's " + knocked);
					}
				}
			}
			// Outside a field vanilla's packet stands as it is.
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				bodies.server.setDeltaMovement(0.0, 5.0, 0.0);
				bodies.server.connection.send(new ClientboundSetEntityMotionPacket(bodies.server));
				for (Packet<?> packet : bodies.drain()) {
					if (packet instanceof ClientboundCustomPayloadPacket custom
							&& custom.payload() instanceof EntitySyncMotionBypassingPacket) {
						faults.add("outside a field the player was sent its velocity whole");
					}
				}
			}
			report(helper, faults);
		}
	}

	/**
	 * A packet built with a vector of its own while the fall kept in world units passes 3.9, sent by the core, which knows
	 * the field, reaches the client as sent (another mod's: {@link #timeFlowForeignMotionPacketKickRisesAsHighAsVanilla}).
	 * A packet built from the player's velocity reaches it whole, once, as the velocity was when the packet was built.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void timeFlowForeignMotionPacketWithItsOwnVectorReachesTheClientAsSent(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			Vec3 kick = new Vec3(0.1, 0.6, 0.1);
			for (float rate : new float[] { FAST, 4.0F }) {
				try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
					bodies.setRate(rate);
					TimeFlowPlayerActions.updateMotionAttributes(bodies.server, TimeFlowPlayerActions.motionRate(bodies.server));
					bodies.deliver(bodies.drain());
					stand(bodies.server, arena.start(), rate);
					stand(bodies.twin, arena.start().add(TWIN), rate);
					for (int tick = 0; tick < 2; tick++) {
						tick(bodies);
					}
					for (Player body : List.of(bodies.server, bodies.twin)) {
						body.setOnGround(false);
						body.setDeltaMovement(0.0, -5.0, 0.0);
					}
					Vec3 falling = bodies.server.getDeltaMovement();
					helper.assertTrue(falling.y < -3.9, "Fixture: the fall at x" + rate + " is within the packet: " + falling);
					// The kick leaves the server's velocity as it was: the client moves the player.
					bodies.server.connection.send(new ClientboundSetEntityMotionPacket(bodies.server.getId(), kick));
					List<Packet<?>> kicked = bodies.drain();
					int whole = wholeMotions(kicked, bodies.server.getId());
					if (whole != 0) {
						faults.add("at x" + rate + " a packet of its own vector sent the player's velocity whole " + whole
								+ " times");
					}
					deliverMotion(helper, bodies, kicked);
					Vec3 kickTaken = bodies.twin.getDeltaMovement();
					if (kickTaken.distanceTo(kick) > EXACT) {
						faults.add("at x" + rate + " the client took " + kickTaken + " of a packet's " + kick);
					}
					bodies.server.connection.send(new ClientboundSetEntityMotionPacket(bodies.server));
					List<Packet<?>> own = bodies.drain();
					whole = wholeMotions(own, bodies.server.getId());
					if (whole != 1) {
						faults.add("at x" + rate + " a packet of the player's velocity sent it whole " + whole + " times");
					}
					deliverMotion(helper, bodies, own);
					Vec3 ownTaken = bodies.twin.getDeltaMovement();
					if (ownTaken.distanceTo(falling) > EXACT) {
						faults.add("at x" + rate + " the client took " + ownTaken + " of the server's " + falling);
					}
					// Built, then the velocity changes before it goes: the packet's vector, as vanilla's.
					ClientboundSetEntityMotionPacket built = new ClientboundSetEntityMotionPacket(bodies.server);
					bodies.server.setDeltaMovement(0.0, -4.5, 0.0);
					bodies.server.connection.send(built);
					deliverMotion(helper, bodies, bodies.drain());
					Vec3 builtTaken = bodies.twin.getDeltaMovement();
					if (builtTaken.distanceTo(falling) > EXACT) {
						faults.add("at x" + rate + " the client took " + builtTaken + " of a packet built from " + falling);
					}
					JojoMod.LOGGER.info(String.format(Locale.ROOT, "[movement-modes] a packet's own vector at x%s: sent %s, "
							+ "client %s; the player's %s, client %s, built before a change %s", rate, kick, kickTaken,
							falling, ownTaken, builtTaken));
				}
			}
			report(helper, faults);
		}
	}

	/**
	 * Another mod's kick or dash in the air, sent as a motion packet of a vector of its own in vanilla's units while the
	 * server's velocity stays as it was, as SlashBlade sends its kick jump: the client rises as high as vanilla's and
	 * dashes as far; sent through vanilla's player list or entity tracker too, which only hand it on. A velocity another
	 * mod read and sends back reaches the client as the server keeps it. The core's own packet of a vector, and another
	 * mod's packet built from the player, go as they are.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowForeignMotionPacketKickRisesAsHighAsVanilla(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			Vec3 high = arena.start().add(0.0, 40.0, 0.0);
			List<String> faults = new ArrayList<>();
			Vec3 kick = new Vec3(0.0, 0.6, 0.0);
			Vec3 dash = new Vec3(0.8, 0.0, 0.0);
			Flight vanillaKick = packetFlight(helper, high, 1.0F, kick);
			Flight vanillaDash = packetFlight(helper, high, 1.0F, dash);
			helper.assertTrue(vanillaKick.apex() > 2.0, "Fixture: vanilla's kick rose " + vanillaKick.apex());
			helper.assertTrue(vanillaDash.at().x > 5.0, "Fixture: vanilla's dash went " + vanillaDash.at());
			for (float rate : new float[] { 4.0F, FAST }) {
				Flight kicked = packetFlight(helper, high, rate, kick);
				Flight dashed = packetFlight(helper, high, rate, dash);
				Flight toAll = packetFlight(helper, high, rate, kick, TimeFlowMovementModesGameTests::sendToAll);
				Flight tracked = packetFlight(helper, high, rate, kick, SimulatedMover::sendMotionToTrackers);
				JojoMod.LOGGER.info(String.format(Locale.ROOT, "[movement-modes] another mod's packet at x%s: a kick rose "
						+ "%.6f, vanilla's %.6f; a dash went %.6f, vanilla's %.6f; a kick through the player list rose %.6f, "
						+ "through the entity tracker %.6f", rate, kicked.apex(), vanillaKick.apex(), dashed.at().x,
						vanillaDash.at().x, toAll.apex(), tracked.apex()));
				if (Math.abs(kicked.apex() - vanillaKick.apex()) > 0.015) {
					faults.add("another mod's kick at x" + rate + " rose to " + kicked.apex() + ", vanilla's to "
							+ vanillaKick.apex());
				}
				if (Math.abs(toAll.apex() - vanillaKick.apex()) > 0.015) {
					faults.add("another mod's kick through the player list at x" + rate + " rose to " + toAll.apex()
							+ ", vanilla's to " + vanillaKick.apex());
				}
				if (Math.abs(tracked.apex() - vanillaKick.apex()) > 0.015) {
					faults.add("another mod's kick through the entity tracker at x" + rate + " rose to " + tracked.apex()
							+ ", vanilla's to " + vanillaKick.apex());
				}
				if (Math.abs(dashed.at().x - vanillaDash.at().x) > 0.015) {
					faults.add("another mod's dash at x" + rate + " went " + dashed.at().x + " by film tick " + FLIGHT
							+ ", vanilla's " + vanillaDash.at().x);
				}
				try (TimeFlowSyncedBodies bodies = fallingBodies(helper, high, rate)) {
					Vec3 kept = bodies.server.getDeltaMovement();
					Vec3 read = sendAndTake(helper, bodies, () -> SimulatedMover.sendReadMotion(bodies.server), -1, faults,
							"at x" + rate + " a velocity another mod read and sent back");
					if (read.distanceTo(kept) > 1.0E-6) {
						faults.add("at x" + rate + " the client took " + read + " of a velocity another mod read and "
								+ "sent back, the server's " + kept);
					}
					Vec3 core = sendAndTake(helper, bodies, () -> bodies.server.connection.send(
							new ClientboundSetEntityMotionPacket(bodies.server.getId(), kick)), 0, faults,
							"at x" + rate + " the core's kick");
					if (core.distanceTo(kick) > EXACT) {
						faults.add("at x" + rate + " the client took " + core + " of the core's kick " + kick);
					}
					sendAndTake(helper, bodies, () -> sendToAll(bodies.server, kick), 1, faults,
							"at x" + rate + " another mod's kick through the player list");
					sendAndTake(helper, bodies, () -> SimulatedMover.sendMotionToTrackers(bodies.server, kick), 1, faults,
							"at x" + rate + " another mod's kick through the entity tracker");
					// Built from the player: the field's own velocity, kept in world units.
					Vec3 rising = new Vec3(0.0, 0.5, 0.0);
					bodies.server.setDeltaMovement(rising);
					Vec3 own = sendAndTake(helper, bodies, () -> SimulatedMover.sendOwnMotion(bodies.server), 0, faults,
							"at x" + rate + " another mod's packet built from the player");
					if (own.distanceTo(rising) > EXACT) {
						faults.add("at x" + rate + " the client took " + own + " of another mod's packet built from the "
								+ "player's " + rising);
					}
				}
			}
			report(helper, faults);
		}
	}

	/** The client's body after a packet: its highest point and where it was at film tick FLIGHT. */
	private record Flight(double apex, Vec3 at) {}

	// After another mod's packet of this vector, sent while the bodies fall as from half a block a vanilla tick.
	private static Flight packetFlight(GameTestHelper helper, Vec3 origin, float rate, Vec3 vector) {
		return packetFlight(helper, origin, rate, vector, SimulatedMover::sendMotion);
	}

	private static Flight packetFlight(GameTestHelper helper, Vec3 origin, float rate, Vec3 vector,
			BiConsumer<ServerPlayer, Vec3> send) {
		try (TimeFlowSyncedBodies bodies = fallingBodies(helper, origin, rate)) {
			send.accept(bodies.server, vector);
			deliverMotion(helper, bodies, bodies.drain());
			Vec3 start = bodies.twin.position();
			double apex = 0.0;
			Vec3 at = null;
			for (int tick = 0; tick * rate < FLIGHT; tick++) {
				bodies.twin.tick();
				Vec3 moved = bodies.twin.position().subtract(start);
				apex = Math.max(apex, moved.y);
				if ((tick + 1) * rate == FLIGHT) {
					at = moved;
				}
			}
			helper.assertTrue(at != null && !bodies.twin.onGround(), "Fixture: the flight at x" + rate + " of " + vector
					+ " did not stay in the air to film tick " + FLIGHT);
			return new Flight(apex, at);
		}
	}

	// Another mod's packet to every player in the server's list, with the bodies' player in it as a joined player is.
	private static void sendToAll(ServerPlayer player, Vec3 motion) {
		List<ServerPlayer> players = listedPlayers(player.server.getPlayerList());
		players.add(player);
		try {
			SimulatedMover.sendMotionToAll(player, motion);
		}
		finally {
			players.remove(player);
		}
	}

	@SuppressWarnings("unchecked")
	private static List<ServerPlayer> listedPlayers(PlayerList list) {
		try {
			Field field = PlayerList.class.getDeclaredField("players");
			field.setAccessible(true);
			return (List<ServerPlayer>) field.get(list);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not reach PlayerList.players", error);
		}
	}

	private static TimeFlowSyncedBodies fallingBodies(GameTestHelper helper, Vec3 origin, float rate) {
		TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, origin);
		bodies.setRate(rate);
		TimeFlowPlayerActions.updateMotionAttributes(bodies.server, TimeFlowPlayerActions.motionRate(bodies.server));
		bodies.deliver(bodies.drain());
		floating(bodies.server, origin, rate);
		floating(bodies.twin, origin.add(TWIN), rate);
		for (Player body : List.of(bodies.server, bodies.twin)) {
			body.setDeltaMovement(0.0, TimeFlowPlayerActions.verticalInMotionUnits(body, -0.5), 0.0);
		}
		return bodies;
	}

	// What the client's body holds after a packet sent now; wholes < 0: any number of whole velocities sent after it.
	private static Vec3 sendAndTake(GameTestHelper helper, TimeFlowSyncedBodies bodies, Runnable send, int wholes,
			List<String> faults, String what) {
		bodies.deliver(bodies.drain());
		bodies.twin.setDeltaMovement(Vec3.ZERO);
		send.run();
		List<Packet<?>> packets = bodies.drain();
		int sent = wholeMotions(packets, bodies.server.getId());
		if (wholes >= 0 && sent != wholes) {
			faults.add(what + " was followed by " + sent + " whole velocities, not " + wholes);
		}
		deliverMotion(helper, bodies, packets);
		return bodies.twin.getDeltaMovement();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFluidCurrentsCarryAtTheRate(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			// Two channels, the twin's 14 blocks on: a source against a wall and the flow falling away from it.
			for (int offset : new int[] { 0, 14 }) {
				channel(arena, offset, Blocks.WATER.defaultBlockState(), 1, 7);
			}
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("standing in a water current", arena.start()).ticks(32).settled()
					.steady(16, 0.02), faults);
			assertCourse(helper, new Course("wading down a water current", arena.start()).ticks(24).settled()
					.steer((body, tick) -> body.zza = 1.0F).steady(12, 0.02), faults);
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowLavaCurrentCarriesAtTheRate(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			for (int offset : new int[] { 0, 14 }) {
				channel(arena, offset, Blocks.LAVA.defaultBlockState(), 2, 3);
			}
			List<String> faults = new ArrayList<>();
			// A ServerPlayer skips LivingEntity.checkFallDamage, where NeoForge pushes every fluid once more after the
			// move; a client's player does not. In lava the two part at any rate, so only the server's path is followed.
			// Standing still, vanilla's lava current turns on the cut of a velocity under 0.003 and its least push,
			// judged each vanilla tick; a field tick judges them once.
			assertCourse(helper, new Course("wading down a lava current", arena.start()).ticks(24).settled()
					.steer((body, tick) -> body.zza = 1.0F).parity(Double.POSITIVE_INFINITY).steady(12, 0.02), faults);
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowSneakingDownWaterFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor().fill(Blocks.WATER, 8);
			FluidType water = NeoForgeMod.WATER_TYPE.value();
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("sneaking down through water", arena.start().add(0.0, 6.0, 0.0)).ticks(24)
					.place(TimeFlowMovementModesGameTests::floating).steer((body, tick) -> {
						body.setShiftKeyDown(true);
						TimeFlowPlayerActions.sinkInFluid(body, water, () -> body.sinkInFluid(water));
					}).film(EXACT, Double.NaN).steady(12, 0.02), faults);
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowSneakingToALedgeFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			// A ledge a block long for each body: a sneak stops at its edge.
			for (int z : new int[] { -1, 0, 13, 14 }) {
				for (int x = -1; x <= 1; x++) {
					arena.set(x, -1, z, Blocks.STONE.defaultBlockState());
				}
			}
			List<String> faults = new ArrayList<>();
			Run vanilla = assertCourse(helper, new Course("sneaking to a ledge", arena.start()).ticks(24).settled()
					.steer((body, tick) -> {
						body.setShiftKeyDown(true);
						body.zza = 0.3F;
					}).film(BACK_OFF, EXACT), faults);
			helper.assertTrue(vanilla.film()[24].z > 0.45, "Fixture: the sneak did not reach the ledge's edge");
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowCrawlingFollowsTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			for (int z = -1; z <= Arena.LENGTH; z++) {
				for (int x = -1; x <= 1; x++) {
					arena.set(x, 1, z, Blocks.STONE.defaultBlockState());
				}
			}
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("crawling under a block", arena.start()).settled()
					.steer((body, tick) -> body.zza = 0.3F).film(0.01, EXACT), faults);
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowVinesAndScaffoldingClimbOnTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.SOUTH, true);
			BlockState scaffolding = Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE, 0);
			for (int z : new int[] { 0, 14 }) {
				for (int y = 0; y < 16; y++) {
					arena.set(0, y, z + 1, Blocks.STONE.defaultBlockState());
					arena.set(0, y, z, vine);
					arena.set(1, y, z, scaffolding);
				}
			}
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("climbing a vine", arena.start()).settled()
					.steer((body, tick) -> body.zza = 1.0F).steady(8, 0.02), faults);
			Vec3 column = arena.start().add(1.0, 0.0, 0.0);
			assertCourse(helper, new Course("climbing scaffolding", column).settled()
					.steer((body, tick) -> body.setJumping(true)).steady(8, 0.02), faults);
			assertCourse(helper, new Course("sneaking down scaffolding", column.add(0.0, 10.0, 0.0))
					.place(TimeFlowMovementModesGameTests::floating).steer((body, tick) -> body.setShiftKeyDown(true))
					.steady(8, 0.02), faults);
			report(helper, faults);
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowLevitationAndSlowFallingFollowTheFilm(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			List<String> faults = new ArrayList<>();
			assertCourse(helper, new Course("levitating", arena.start()).ticks(96).place((body, origin, rate) -> {
				stand(body, origin, rate);
				body.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 2_000, 1));
			}).film(EXACT, Double.NaN).steady(64, 0.02), faults);
			assertLanding(helper, new Course("falling slowly", arena.start().add(0.0, 6.0, 0.0)).ticks(48)
					.place((body, origin, rate) -> {
						floating(body, origin, rate);
						body.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 2_000));
					}).film(EXACT, Double.NaN), faults);
			assertLanding(helper, new Course("falling", arena.start().add(0.0, 8.0, 0.0)).ticks(32)
					.place(TimeFlowMovementModesGameTests::floating).film(EXACT, Double.NaN), faults);
			report(helper, faults);
		}
	}

	/** The course, and a landing at vanilla's film tick: a field tick of r vanilla ticks lands at the end of its own. */
	static void assertLanding(GameTestHelper helper, Course course, List<String> faults) {
		Run vanilla = assertCourse(helper, course, faults);
		helper.assertTrue(vanilla.landed() > 0, "Fixture: the vanilla run did not land while " + course.name);
		for (float rate : RATES) {
			int landed = run(helper, course, rate).landed();
			double filmLanding = (landed + 1) * rate;
			if (landed < 0 || Math.abs(filmLanding - (vanilla.landed() + 1)) > Math.max(1.0, rate)) {
				faults.add(course.name + " at x" + rate + " landed at film tick " + filmLanding + ", vanilla at "
						+ (vanilla.landed() + 1));
			}
		}
	}

	static Run assertCourse(GameTestHelper helper, Course course, List<String> faults) {
		Run vanilla = run(helper, course, 1.0F);
		boolean moved = false;
		for (Vec3 at : vanilla.film()) {
			moved |= at != null && at.length() > 0.01;
		}
		helper.assertTrue(moved, "Fixture: nothing moved while " + course.name);
		for (float rate : RATES) {
			compare(course, rate, vanilla, run(helper, course, rate), faults);
		}
		return vanilla;
	}

	private static void compare(Course course, float rate, Run vanilla, Run actual, List<String> faults) {
		double across = 0.0;
		double up = 0.0;
		int acrossAt = 0;
		int upAt = 0;
		int last = course.filmTicks;
		if (course.untilLanding && vanilla.landed() >= 0) {
			last = Math.min(last, vanilla.landed() + 1 - (int) Math.ceil(Math.max(1.0F, rate)));
		}
		for (int filmTick = 1; filmTick <= last; filmTick++) {
			Vec3 observed = actual.film()[filmTick];
			if (observed == null) {
				continue;
			}
			Vec3 expected = vanilla.film()[filmTick];
			double gapAcross = Math.hypot(observed.x - expected.x, observed.z - expected.z);
			double gapUp = Math.abs(observed.y - expected.y);
			if (gapAcross > across) {
				across = gapAcross;
				acrossAt = filmTick;
			}
			if (gapUp > up) {
				up = gapUp;
				upAt = filmTick;
			}
		}
		double apexGap = Math.abs(actual.apex() - vanilla.apex());
		double steadyGap = Double.NaN;
		if (course.steadyFrom >= 0) {
			Vec3 expected = vanilla.film()[course.filmTicks].subtract(vanilla.film()[course.steadyFrom]);
			Vec3 observed = actual.film()[course.filmTicks].subtract(actual.film()[course.steadyFrom]);
			steadyGap = observed.distanceTo(expected) / expected.length();
		}
		JojoMod.LOGGER.info(String.format(Locale.ROOT,
				"[movement-modes] %s at x%s: across %.6f (film %d), up %.6f (film %d), apex %.6f vs %.6f, steady %.5f",
				course.name, rate, across, acrossAt, up, upAt, actual.apex(), vanilla.apex(), steadyGap));
		String at = course.name + " at x" + rate;
		if (steadyGap > course.steady) {
			faults.add(at + " moved from film tick " + course.steadyFrom + " on " + steadyGap + " of vanilla's way off it");
		}
		if (across > course.across) {
			faults.add(at + " left vanilla's path across by " + across + " at film tick " + acrossAt);
		}
		if (up > course.up) {
			faults.add(at + " left vanilla's path up or down by " + up + " at film tick " + upAt);
		}
		if (apexGap > course.apex) {
			faults.add(at + " rose to " + actual.apex() + ", vanilla to " + vanilla.apex());
		}
	}

	static Run run(GameTestHelper helper, Course course, float rate) {
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, course.origin)) {
			bodies.setRate(rate);
			// The twin knows the rate before anything is asked of it, as a client inside a field does.
			TimeFlowPlayerActions.updateMotionAttributes(bodies.server, TimeFlowPlayerActions.motionRate(bodies.server));
			bodies.deliver(bodies.drain());
			course.place.place(bodies.server, course.origin, rate);
			course.place.place(bodies.twin, course.origin.add(TWIN), rate);
			// Four film ticks, and two ticks at least: the first gives a body at rest its sink, the second lands it.
			int settle = course.settle ? Math.max(2, (int) Math.ceil(4.0F / rate)) : 0;
			for (int tick = 0; tick < settle; tick++) {
				tick(bodies);
				Vec3 server = bodies.server.position().subtract(course.origin);
				Vec3 twin = bodies.twin.position().subtract(course.origin.add(TWIN));
				if (server.distanceTo(twin) > course.parity) {
					helper.fail("The client's body left the server's while settling for " + course.name + " at x" + rate
							+ ", in tick " + tick + ": server " + describe(bodies.server, server) + ", client "
							+ describe(bodies.twin, twin));
				}
			}
			Runnable beforeTick = course.start.begin(helper, bodies);
			Vec3 serverStart = bodies.server.position();
			Vec3 twinStart = bodies.twin.position();
			Vec3[] film = new Vec3[course.filmTicks + 1];
			double apex = 0.0;
			double lowest = 0.0;
			int spinning = 0;
			int landed = -1;
			int ticks = (int) Math.ceil(course.filmTicks / rate);
			for (int tick = 0; tick < ticks; tick++) {
				float filmTick = tick * rate;
				course.steer.steer(bodies.server, filmTick);
				course.steer.steer(bodies.twin, filmTick);
				beforeTick.run();
				tick(bodies);
				if (tick == 0) {
					helper.assertTrue(TimeFlowPlayerActions.motionRate(bodies.server) == rate
							&& TimeFlowPlayerActions.motionRate(bodies.twin) == rate,
							"Fixture: " + course.name + " did not run at x" + rate);
				}
				Vec3 moved = bodies.server.position().subtract(serverStart);
				Vec3 twinMoved = bodies.twin.position().subtract(twinStart);
				if (moved.distanceTo(twinMoved) > course.parity) {
					helper.fail("The client's body left the server's while " + course.name + " at x" + rate
							+ ", in tick " + tick + ": server " + describe(bodies.server, moved) + ", client "
							+ describe(bodies.twin, twinMoved));
				}
				apex = Math.max(apex, moved.y);
				lowest = Math.min(lowest, moved.y);
				if (bodies.server.isAutoSpinAttack()) {
					spinning++;
				}
				if (landed < 0 && bodies.server.onGround()) {
					landed = tick;
				}
				float after = (tick + 1) * rate;
				if (after == (int) after && after <= course.filmTicks) {
					film[(int) after] = moved;
				}
			}
			return new Run(film, apex, lowest, spinning, landed);
		}
	}

	private static String describe(Player body, Vec3 moved) {
		return String.format(Locale.ROOT, "moved %s velocity %s%s%s%s%s pose %s fire %d hurt %d", moved,
				body.getDeltaMovement(), body.onGround() ? " grounded" : "", body.isInWater() ? " in water" : "",
				body.isInLava() ? " in lava" : "", body.isAutoSpinAttack() ? " spinning" : "", body.getPose(),
				body.getRemainingFireTicks(), body.hurtTime);
	}

	private static void tick(TimeFlowSyncedBodies bodies) {
		bodies.tickServer();
		bodies.deliver(bodies.drain());
		bodies.twin.tick();
	}

	static void report(GameTestHelper helper, List<String> faults) {
		helper.assertTrue(faults.isEmpty(), "Left the film: " + faults);
		helper.succeed();
	}

	static void stand(Player body, Vec3 origin, float rate) {
		body.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
		body.setOnGround(true);
		body.setDeltaMovement(Vec3.ZERO);
	}

	static void floating(Player body, Vec3 origin, float rate) {
		body.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
		body.setOnGround(false);
		body.setDeltaMovement(Vec3.ZERO);
	}

	private static void flying(Player body, Vec3 origin, float rate) {
		floating(body, origin, rate);
		body.getAbilities().mayfly = true;
		body.getAbilities().flying = true;
	}

	/** A glider at this pitch, moving at this vanilla-unit velocity: its vertical part in world units. */
	static Place gliding(float pitch, Vec3 velocity) {
		return (body, origin, rate) -> {
			floating(body, origin, rate);
			body.setXRot(pitch);
			body.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
			body.setDeltaMovement(velocity.x, velocity.y * rate, velocity.z);
			body.startFallFlying();
		};
	}

	// LocalPlayer.aiStep's climb or descent input in creative flight, as its mixin hands it on
	private static void flightInput(Player body, int direction) {
		TimeFlowPlayerActions.setFlightMotion(body, flightMotion(body, direction), body::setDeltaMovement);
	}

	// The same under a turned gravity, through both wrappers of the call, the gravity's outside or inside the other's
	private static void flightInput(Player body, int direction, boolean gravityOutside) {
		Vec3 vanilla = flightMotion(body, direction);
		if (gravityOutside) {
			DirectionalGravityRuntime.setFlightMotion(body, vanilla,
					motion -> TimeFlowPlayerActions.setFlightMotion(body, motion, body::setDeltaMovement));
		}
		else {
			TimeFlowPlayerActions.setFlightMotion(body, vanilla,
					motion -> DirectionalGravityRuntime.setFlightMotion(body, motion, body::setDeltaMovement));
		}
	}

	// The velocity LocalPlayer.aiStep sets: the input added along the world's up
	private static Vec3 flightMotion(Player body, int direction) {
		return body.getDeltaMovement().add(0.0, (float) direction * body.getAbilities().getFlyingSpeed() * 3.0F, 0.0);
	}

	private static Place flyingUnder(Direction gravity) {
		return (body, origin, rate) -> {
			flying(body, origin, rate);
			DirectionalGravityApi.bind(body, FLIGHT_GRAVITY, turned -> gravity);
		};
	}

	private static FireworkRocketEntity rocket(Player body) {
		FireworkRocketEntity rocket = new FireworkRocketEntity(body.level(), new ItemStack(Items.FIREWORK_ROCKET), body);
		// Burning for the whole course at every rate: its own time is the world's.
		CompoundTag saved = new CompoundTag();
		rocket.addAdditionalSaveData(saved);
		saved.putInt("Life", 0);
		saved.putInt("LifeTime", ROCKET_LIFETIME);
		rocket.readAdditionalSaveData(saved);
		return rocket;
	}

	private static void launchRiptide(GameTestHelper helper, Player body) {
		helper.assertTrue(body.isInWaterOrRain(), "Fixture: the Riptide user is not in water");
		ItemStack trident = body.getMainHandItem();
		trident.releaseUsing(body.level(), body, trident.getUseDuration(body) - 10);
		helper.assertTrue(body.isAutoSpinAttack(), "Fixture: the trident did not launch a Riptide spin");
	}

	/** A fluid falling away from a source against a wall, a block a level, as far as it flows. */
	// Walled on three sides, the flow is already what its fluid ticks would make it: they run on the world's clock, which
	// a course at another rate spends at another pace.
	private static void channel(Arena arena, int offset, BlockState fluid, int drop, int length) {
		for (int x = -1; x <= 1; x++) {
			arena.set(x, 0, offset - 1, Blocks.STONE.defaultBlockState());
			for (int z = 0; z <= length; z++) {
				arena.set(x, 0, offset + z, fluid.setValue(LiquidBlock.LEVEL, Math.min(7, z * drop)));
			}
		}
		for (int z = -1; z <= length; z++) {
			arena.set(-2, 0, offset + z, Blocks.STONE.defaultBlockState());
			arena.set(2, 0, offset + z, Blocks.STONE.defaultBlockState());
		}
	}

	static void deliverTrackedMotion(GameTestHelper helper, TimeFlowSyncedBodies bodies) {
		new ServerEntity(bodies.level, bodies.server, 1, true, packet -> {}).sendChanges();
		deliverMotion(helper, bodies, bodies.drain());
	}

	// The player's own velocity packets as its client takes them, in their order: vanilla's, then the whole one
	static int wholeMotions(List<Packet<?>> packets, int id) {
		int count = 0;
		for (Packet<?> packet : packets) {
			if (packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof EntitySyncMotionBypassingPacket whole && whole.entityId() == id) {
				count++;
			}
		}
		return count;
	}

	private static void deliverMotion(GameTestHelper helper, TimeFlowSyncedBodies bodies, List<Packet<?>> packets) {
		bodies.deliver(packets);
		boolean motionSent = false;
		for (Packet<?> packet : packets) {
			if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.getId() == bodies.server.getId()) {
				FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
				try {
					ClientboundSetEntityMotionPacket.STREAM_CODEC.encode(wire, motion);
					ClientboundSetEntityMotionPacket received = ClientboundSetEntityMotionPacket.STREAM_CODEC.decode(wire);
					bodies.twin.lerpMotion(received.getXa(), received.getYa(), received.getZa());
					motionSent = true;
				}
				finally {
					wire.release();
				}
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof EntitySyncMotionBypassingPacket whole
					&& whole.entityId() == bodies.server.getId()) {
				RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), bodies.level.registryAccess());
				try {
					EntitySyncMotionBypassingPacket.Handler.STREAM_CODEC.encode(wire, whole);
					Vec3 received = EntitySyncMotionBypassingPacket.Handler.STREAM_CODEC.decode(wire).deltaMovement();
					// EntitySyncMotionBypassingPacket.Handler, as the client applies it
					bodies.twin.lerpMotion(received.x, received.y, received.z);
				}
				finally {
					wire.release();
				}
			}
		}
		helper.assertTrue(motionSent, "Fixture: the server did not send the player its own velocity");
	}

	// Below and behind the eyes, so the push lifts as well as throws, down the corridor.
	private static void explode(GameTestHelper helper, TimeFlowSyncedBodies bodies) {
		Vec3 center = bodies.server.position().add(0.0, 0.1, -1.5);
		bodies.level.explode(null, center.x, center.y, center.z, 2.0F, Level.ExplosionInteraction.NONE);
		for (Packet<?> packet : bodies.drain()) {
			if (packet instanceof ClientboundExplodePacket blast) {
				RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), bodies.level.registryAccess());
				try {
					ClientboundExplodePacket.STREAM_CODEC.encode(wire, blast);
					ClientboundExplodePacket received = ClientboundExplodePacket.STREAM_CODEC.decode(wire);
					Vec3 before = bodies.twin.getDeltaMovement();
					// ClientPacketListenerTimeFlowImpulseMixin, as the client applies the packet's push.
					bodies.twin.setDeltaMovement(TimeFlowPlayerActions.motionWithImpulse(bodies.twin, before, before.add(
							received.getKnockbackX(), received.getKnockbackY(), received.getKnockbackZ())));
					return;
				}
				finally {
					wire.release();
				}
			}
		}
		helper.fail("Fixture: the explosion did not send the player a blast packet");
	}

	// One of the core's own explosions where explode puts vanilla's: CustomExplosion.explode on the server, and its push
	// as CustomExplosionPacket carries it, in floats, to the client.
	private static void coreBlast(GameTestHelper helper, TimeFlowSyncedBodies bodies) {
		Vec3 center = bodies.server.position().add(0.0, 0.1, -1.5);
		CustomExplosion blast = new CustomExplosion(bodies.level, null, null, center.x, center.y, center.z, 2.0F, false,
				Explosion.BlockInteraction.KEEP) {
			@Override
			public ResourceLocation getExplosionType() {
				return null;
			}
		};
		helper.assertTrue(CustomExplosion.explode(blast), "Fixture: the core's blast did not go off");
		Vec3 push = blast.getHitPlayers().get(bodies.server);
		helper.assertTrue(push != null, "Fixture: the core's blast did not reach the player");
		Vec3 received = new Vec3((float) push.x, (float) push.y, (float) push.z);
		bodies.twin.setDeltaMovement(bodies.twin.getDeltaMovement()
				.add(TimeFlowPlayerActions.impulseInMotionUnits(bodies.twin, received)));
	}
}
