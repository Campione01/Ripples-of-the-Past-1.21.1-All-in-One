package rotp.core.gametest;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.subsystems.time.MotionTimeScale;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * The server's checks on a field player's moves: a client in a fast field moves its film's way in a packet without
 * being sent back for moving too quickly, from the tick its field begins, for two seconds after it ends too, and then
 * vanilla's limit holds again; a slow field keeps vanilla's limit, and there a jump's float stays far inside the time
 * before a kick for floating. A client's sprint up
 * and down stairs and over steps, many film steps a packet, is taken where the client put it, and the tracker shows
 * it to others in order, each place where the player was.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowMoveCheckGameTests {
	private static final String BATCH = "time_flow_move_check";
	// A sprint-jump's way in a tick at 20 times; vanilla sends back anything past 10 blocks a packet on foot.
	private static final double FIELD_WAY = 12.0;
	// Inside vanilla's limit of 10 blocks a packet.
	private static final double VANILLA_WAY = 9.0;
	private static final float NEAR_VANILLA_RATE = 1.3F;
	private static final int HOLD_TICKS = 40;
	private static final float[] CLIMB_RATES = { 4.0F, 20.0F, 0.25F };
	// Film ticks enough for a sprint over the whole course.
	private static final int CLIMB_FILM = 160;
	// A tracked position goes to others in 1/4096 of a block.
	private static final double TRACKED_ROUNDING = 1.0 / 2048.0;
	// Vanilla's ServerEntity for a player: the update interval and the delta tracking of EntityType.PLAYER.
	private static final int PLAYER_UPDATE_INTERVAL = 2;

	private TimeFlowMoveCheckGameTests() {}

	@FunctionalInterface
	private interface Watch {
		/** After the server took a tick's packet: false ends the climb. */
		boolean tick(int tick, TimeFlowSyncedBodies bodies, List<Packet<?>> toThePlayer);
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFastFieldMovesAreNotTooQuick(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				helper.assertFalse(accepted(bodies, FIELD_WAY, () -> {}),
						"Fixture: vanilla took " + FIELD_WAY + " blocks a packet");
				helper.assertTrue(accepted(bodies, FIELD_WAY, () -> bodies.setRate(20.0F)),
						"A client at 20 times was sent back in the tick its field began");
				helper.assertTrue(accepted(bodies, FIELD_WAY, () -> {}),
						"A client at 20 times was sent back for moving too quickly");
				bodies.setRate(1.0F);
				for (int tick = 0; tick < HOLD_TICKS - 10; tick++) {
					bodies.server.connection.tick();
				}
				helper.assertTrue(accepted(bodies, -FIELD_WAY, () -> {}),
						"A client was sent back within two seconds of its field's end, before the end could reach it");
				for (int tick = 0; tick < 10; tick++) {
					bodies.server.connection.tick();
				}
				helper.assertFalse(accepted(bodies, FIELD_WAY, () -> {}),
						"Vanilla's limit did not hold again after the field");
				// The limit is on the square of the way: at 1.3 times, 12 blocks are 9.2 of vanilla's, which takes 10.
				helper.assertTrue(accepted(bodies, FIELD_WAY, () -> bodies.setRate(NEAR_VANILLA_RATE)),
						"A client at " + NEAR_VANILLA_RATE + " times was sent back for the way vanilla's limit takes at its rate");
				bodies.setRate(0.25F);
				for (int tick = 0; tick <= HOLD_TICKS; tick++) {
					bodies.server.connection.tick();
				}
				helper.assertTrue(accepted(bodies, -VANILLA_WAY, () -> {}),
						"A client at a quarter of the rate was sent back for a way vanilla takes");
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowSlowFieldJumpsAreNotKickedForFloating(GameTestHelper helper)
			throws ReflectiveOperationException {
		Method limit = ServerGamePacketListenerImpl.class.getDeclaredMethod("getMaximumFlyingTicks", Entity.class);
		limit.setAccessible(true);
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
				int vanillaLimit = (int) limit.invoke(bodies.server.connection, bodies.server);
				// A jump is in the air about 12 vanilla ticks, with Slow Falling about 20.
				int vanillaFloat = 20;
				for (float rate : new float[] { 0.25F, 1.0F / 16.0F }) {
					bodies.setRate(rate);
					TimeFlowPlayerActions.updateMotionAttributes(bodies.server,
							TimeFlowPlayerActions.motionRate(bodies.server));
					int ticks = (int) limit.invoke(bodies.server.connection, bodies.server);
					double floatTicks = vanillaFloat / rate;
					helper.assertTrue(ticks >= vanillaLimit / (rate * rate) - 1 && ticks > 4.0 * floatTicks,
							"At x" + rate + " a float of " + floatTicks + " ticks has " + ticks
									+ " before the kick, gravity " + bodies.server.getGravity() + " of "
									+ MotionTimeScale.baseGravity(bodies.server));
				}
			}
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFieldClimbIsNotSentBack(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			climbCourse(arena);
			List<String> faults = new ArrayList<>();
			for (float rate : CLIMB_RATES) {
				climb(helper, arena, rate, (tick, bodies, toThePlayer) -> {
					Vec3 client = bodies.twin.position();
					if (toThePlayer.stream().anyMatch(ClientboundPlayerPositionPacket.class::isInstance)) {
						faults.add("x" + rate + " tick " + tick + ": sent back from " + client);
						return false;
					}
					if (bodies.server.position().distanceTo(client) > 1.0E-9) {
						faults.add("x" + rate + " tick " + tick + ": the server put the player at "
								+ bodies.server.position() + ", its client at " + client);
						return false;
					}
					return true;
				});
			}
			helper.assertTrue(faults.isEmpty(), "A field client's climb was not taken: " + faults);
			helper.succeed();
		}
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void timeFlowFieldPlayerIsTrackedInOrder(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			climbCourse(arena);
			List<String> faults = new ArrayList<>();
			for (float rate : CLIMB_RATES) {
				List<Packet<?>> toOthers = new ArrayList<>();
				ServerEntity[] tracker = new ServerEntity[1];
				VecDeltaCodec seen = new VecDeltaCodec();
				int[] lastSeen = new int[1];
				climb(helper, arena, rate, (tick, bodies, toThePlayer) -> {
					if (tracker[0] == null) {
						tracker[0] = new ServerEntity(bodies.level, bodies.server, PLAYER_UPDATE_INTERVAL, true,
								toOthers::add);
						seen.setBase(bodies.server.trackingPosition());
						lastSeen[0] = tick;
					}
					tracker[0].sendChanges();
					for (Packet<?> packet : toOthers) {
						Vec3 at = null;
						if (packet instanceof ClientboundMoveEntityPacket move && move.hasPosition()) {
							at = seen.decode(move.getXa(), move.getYa(), move.getZa());
						}
						else if (packet instanceof ClientboundTeleportEntityPacket teleport) {
							at = new Vec3(teleport.getX(), teleport.getY(), teleport.getZ());
						}
						if (at == null) {
							continue;
						}
						String when = "x" + rate + " tick " + tick + ": ";
						if (at.distanceTo(bodies.server.trackingPosition()) > TRACKED_ROUNDING) {
							faults.add(when + "shown at " + at + ", the player at " + bodies.server.trackingPosition());
						}
						if (at.z < seen.getBase().z - TRACKED_ROUNDING) {
							faults.add(when + "shown back at " + at + " from " + seen.getBase());
						}
						if (tick - lastSeen[0] > PLAYER_UPDATE_INTERVAL) {
							faults.add(when + "shown again only after " + (tick - lastSeen[0]) + " ticks");
						}
						seen.setBase(at);
						lastSeen[0] = tick;
					}
					toOthers.clear();
					return faults.isEmpty();
				});
			}
			helper.assertTrue(faults.isEmpty(), "A field player was not tracked in order: " + faults);
			helper.succeed();
		}
	}

	// One tick of the connection, then what comes before the packet, then a packet that moves the player this far along
	// z: whether the server took it.
	private static boolean accepted(TimeFlowSyncedBodies bodies, double way, Runnable beforePacket) {
		ServerGamePacketListenerImpl connection = bodies.server.connection;
		connection.tick();
		beforePacket.run();
		Vec3 from = bodies.server.position();
		connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(from.x, from.y, from.z + way, true));
		boolean moved = Math.abs(bodies.server.getZ() - (from.z + way)) < 1.0E-6;
		for (Packet<?> packet : bodies.drain()) {
			if (packet instanceof ClientboundPlayerPositionPacket position) {
				connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.getId()));
			}
		}
		return moved;
	}

	// Half-block stairs up four blocks, a landing, the same down, then two single steps.
	private static void climbCourse(Arena arena) {
		arena.floor();
		for (int z = 3; z <= Arena.LENGTH - 3; z++) {
			double height = z <= 10 ? 0.5 * (z - 2) : z <= 14 ? 4.0 : z <= 22 ? 4.0 - 0.5 * (z - 14)
					: z == 23 || z == 25 ? 0.5 : 0.0;
			for (int x = -1; x <= 1; x++) {
				int y = 0;
				for (; y + 1 <= height; y++) {
					arena.set(x, y, z, Blocks.STONE.defaultBlockState());
				}
				if (height > y) {
					arena.set(x, y, z, Blocks.STONE_SLAB.defaultBlockState());
				}
			}
		}
	}

	/**
	 * The client's body sprints over the course at this rate. Each tick the server ticks its player as its connection
	 * does, the client's body ticks, and its place goes to the server in a move packet, as a client sends it.
	 */
	private static void climb(GameTestHelper helper, Arena arena, float rate, Watch watch) {
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
			bodies.setRate(rate);
			TimeFlowPlayerActions.updateMotionAttributes(bodies.server,
					TimeFlowPlayerActions.motionRate(bodies.server));
			bodies.deliver(bodies.drain());
			ServerGamePacketListenerImpl connection = bodies.server.connection;
			Player client = bodies.twin;
			double end = arena.start().z + Arena.LENGTH - 1;
			int ticks = (int) Math.ceil(CLIMB_FILM / rate);
			for (int tick = 0; tick < ticks && client.getZ() < end; tick++) {
				connection.tick();
				List<Packet<?>> toThePlayer = new ArrayList<>(bodies.drain());
				bodies.deliver(toThePlayer);
				client.setSprinting(true);
				client.zza = 1.0F;
				client.tick();
				connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(client.getX(), client.getY(),
						client.getZ(), client.getYRot(), client.getXRot(), client.onGround()));
				List<Packet<?>> answer = bodies.drain();
				bodies.deliver(answer);
				toThePlayer.addAll(answer);
				if (!watch.tick(tick, bodies, toThePlayer)) {
					return;
				}
			}
			helper.assertTrue(client.getZ() >= end, "Fixture: the client's body did not cross the course at x" + rate
					+ " in " + ticks + " ticks, stopped at " + client.position());
		}
	}
}
