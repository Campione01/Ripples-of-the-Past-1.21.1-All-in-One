package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFlowVehiclePacket;
import rotp.core.network.s2c.TrTimeFlowVehiclePosePacket;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFlowPlayback;
import rotp.core.subsystems.time.TimeFlowProgress;
import rotp.core.subsystems.time.TimeFlowVehicleSync;

/**
 * What the server tells the clients tracking a boat or minecart that a time-flow field moves: that it does and at which
 * rate, where each tick left it, and, when the field lets a boat go, what its driver's client carries on from. And the
 * arithmetic a client plays those poses back with.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowVehicleSyncGameTests {
	private static final String BATCH = "time_flow_vehicle_sync";
	private static final double EPS = 1.0E-6;

	private TimeFlowVehicleSyncGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowBoatEntersAFieldAtItsSpeedAndIsHandedBack(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// A half-rate field waits on an even game tick: the test needs one such tick.
		helper.runAfterDelay(2 - Math.floorMod(level.getGameTime(), 2L), () -> {
			helper.assertTrue(level.getGameTime() % 2L == 0L, "Fixture: expected the waiting half-rate tick");
			driveBoatThroughAField(helper);
			helper.succeed();
		});
	}

	private static void driveBoatThroughAField(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos water = helper.absolutePos(new BlockPos(1, 20, 1));
		try (Scene scene = new Scene(helper); Driver driver = new Driver(level); Wire wire = new Wire()) {
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 14; z++) {
					scene.set(water.offset(x, -1, z), Blocks.STONE.defaultBlockState());
					scene.set(water.offset(x, 0, z), Blocks.WATER.defaultBlockState());
				}
			}
			Boat boat = scene.spawn(EntityType.BOAT, Vec3.atBottomCenterOf(water).add(0, 0.75, 0));
			driver.mount(helper, boat);

			// The driver's client rows: two packets a fifth of a block and six degrees apart.
			level.tickNonPassenger(boat);
			driver.player.connection.handleMoveVehicle(vehicleMove(boat.position().add(0, 0, 0.2), 0.0F));
			level.tickNonPassenger(boat);
			Vec3 handedOver = boat.position().add(0, 0, 0.2);
			driver.player.connection.handleMoveVehicle(vehicleMove(handedOver, 6.0F));
			helper.assertTrue(boat.position().distanceTo(handedOver) < EPS && boat.getYRot() == 6.0F && wire.sent.isEmpty()
					&& Float.isNaN(TimeFlowVehicleSync.announcedRate(boat)),
					"Fixture: the plain boat did not follow its driver, or was announced to its clients");

			// The entity tracker's own packets for the boat, as its clients get them beside the field's.
			List<Packet<?>> tracked = new ArrayList<>();
			ServerEntity tracker = new ServerEntity(level, boat, 3, true, tracked::add);
			UUID field = TimeFlowFields.add(level.getServer(), field(level, 4.0F, boat));
			try {
				driver.outbound.clear();
				level.tickNonPassenger(boat);
				tracker.sendChanges();
				// Four steps from the speed and the turn the client had: 0.2 and 6 degrees, a tenth less each step.
				double moved = boat.getZ() - handedOver.z;
				helper.assertTrue(moved > 0.58 && moved < 0.66, "The field boat did not carry on at its driver's speed: "
						+ moved + " blocks in four steps");
				helper.assertTrue(boat.getYRot() > 23.0F && boat.getYRot() < 26.0F,
						"The field boat did not carry on its driver's turn: yaw " + boat.getYRot());
				helper.assertTrue(wire.sent.size() == 2 && wire.sent.get(0) instanceof TrTimeFlowVehiclePacket entered
						&& entered.entityId() == boat.getId() && entered.rate() == 4.0F && entered.handoff() == null
						&& wire.sent.get(1) instanceof TrTimeFlowVehiclePosePacket pose && isPoseOf(pose, boat)
						&& !pose.relocated() && wire.toTrackersOf(boat) == 2,
						"The first field tick did not announce the boat and then its pose: " + wire.sent);
				helper.assertTrue(TimeFlowVehicleSync.announcedRate(boat) == 4.0F
						&& driver.outbound.stream().filter(ClientboundMoveVehiclePacket.class::isInstance).count() == 1,
						"The boat's rate was not kept, or its driver lost the vanilla pose");

				wire.sent.clear();
				level.tickNonPassenger(boat);
				tracker.sendChanges();
				helper.assertTrue(wire.sent.size() == 1 && wire.sent.getFirst() instanceof TrTimeFlowVehiclePosePacket next
						&& isPoseOf(next, boat) && !next.relocated(), "A tick at the same rate sent more than the pose: "
								+ wire.sent);

				// At half rate the boat moves in every second tick: a tick that leaves it where it was sends no pose.
				wire.sent.clear();
				TimeFlowFields.update(level.getServer(), field, field(level, 0.5F, boat));
				helper.assertTrue(LevelTickRateState.stepsAt(level.getGameTime(), 0.5F, 1) == 0, "Fixture: not a waiting tick");
				Vec3 before = boat.position();
				level.tickNonPassenger(boat);
				tracker.sendChanges();
				helper.assertTrue(wire.sent.size() == 1 && wire.sent.getFirst() instanceof TrTimeFlowVehiclePacket slowed
						&& slowed.entityId() == boat.getId() && slowed.rate() == 0.5F && boat.position().equals(before),
						"The new rate was not announced, or a waiting tick sent a pose: " + wire.sent);

				// Four steps a tick again, so that the last field tick is not one step long.
				wire.sent.clear();
				TimeFlowFields.update(level.getServer(), field, field(level, 4.0F, boat));
				level.tickNonPassenger(boat);
				tracker.sendChanges();
				helper.assertTrue(wire.sent.size() == 2 && wire.sent.get(0) instanceof TrTimeFlowVehiclePacket faster
						&& faster.rate() == 4.0F && wire.sent.get(1) instanceof TrTimeFlowVehiclePosePacket last
						&& isPoseOf(last, boat), "The rate set back was not announced with its pose: " + wire.sent);
				helper.assertTrue(tracked.stream().anyMatch(ClientboundSetEntityMotionPacket.class::isInstance)
						&& tracked.stream().noneMatch(ClientboundTeleportEntityPacket.class::isInstance),
						"Fixture: the tracker should have sent the field boat's speed and no whole position: " + tracked);
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
			}

			// Out of the field the driver's client rows again: it is told where from, how fast and how fast turning.
			wire.sent.clear();
			Vec3 lastPose = boat.position();
			Vec3 velocity = boat.getDeltaMovement();
			float yaw = boat.getYRot();
			level.tickNonPassenger(boat);
			helper.assertTrue(wire.sent.size() == 1 && wire.sent.getFirst() instanceof TrTimeFlowVehiclePacket released
					&& released.entityId() == boat.getId() && !released.isMoved() && released.handoff() != null,
					"Leaving the field did not hand the boat back: " + wire.sent);
			TimeFlowPlayback.Handoff handoff = ((TrTimeFlowVehiclePacket) wire.sent.getFirst()).handoff();
			helper.assertTrue(handoff.isValid() && new Vec3(handoff.x(), handoff.y(), handoff.z()).equals(lastPose)
					&& handoff.yRot() == yaw && new Vec3(handoff.vx(), handoff.vy(), handoff.vz()).equals(velocity)
					&& velocity.z > 0.01, "The hand-back is not the boat's last pose and velocity: " + handoff
							+ ", boat at " + lastPose + " moving " + velocity);
			// Twelve steps of water since the six degrees a tick, a tenth less each: 6 x 0.9^12.
			helper.assertTrue(handoff.turnVelocity() > 1.5F && handoff.turnVelocity() < 1.9F,
					"The hand-back turn is " + handoff.turnVelocity() + " degrees a step");
			helper.assertTrue(Float.isNaN(TimeFlowVehicleSync.announcedRate(boat))
					&& driver.player.getKnownMovement().equals(velocity) && boat.position().equals(lastPose),
					"The handed-back boat is still announced, moved on, or its driver's speed is a field tick's");

			// The driver's client dropped the tracker's steps all the while: the next position is a whole one. And the
			// server's copy standing still is not news that would stop the boat on the client that moves it again.
			tracked.clear();
			for (int pass = 0; pass < 3; pass++) {
				tracker.sendChanges();
			}
			helper.assertTrue(startsWithWholePosition(tracked),
					"The tracker did not place the boat after the field: " + tracked);
			helper.assertTrue(tracked.stream().noneMatch(ClientboundSetEntityMotionPacket.class::isInstance),
					"The tracker told the driver's client that the handed-back boat stands still: " + tracked);

			wire.sent.clear();
			level.tickNonPassenger(boat);
			tracker.sendChanges();
			helper.assertTrue(wire.sent.isEmpty() && tracked.stream().filter(ClientboundTeleportEntityPacket.class::isInstance)
					.count() == 1, "A plain boat was announced, or placed again: " + wire.sent + ", " + tracked);
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowMinecartPosesAreStreamedAndRelocationsMarked(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos start = helper.absolutePos(new BlockPos(1, 20, 1));
		try (Scene scene = new Scene(helper); Driver late = new Driver(level); Wire wire = new Wire()) {
			for (int x = -1; x <= 30; x++) {
				scene.set(start.offset(x, -1, 0), Blocks.STONE.defaultBlockState());
				scene.set(start.offset(x, 0, 0), Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST));
			}
			Minecart cart = scene.spawn(EntityType.MINECART, Vec3.atBottomCenterOf(start).add(0, 0.0625, 0));
			cart.setDeltaMovement(0.3, 0, 0);
			level.tickNonPassenger(cart);
			helper.assertTrue(wire.sent.isEmpty() && cart.getX() > start.getX() + 0.6,
					"Fixture: the plain cart did not roll, or was announced");

			NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(late.player, cart));
			helper.assertTrue(wire.sent.isEmpty(), "A tracker of a plain cart was told of a field");

			// The entity tracker's own packets for the cart: the steps of a rolling cart come as moves.
			List<Packet<?>> tracked = new ArrayList<>();
			ServerEntity tracker = new ServerEntity(level, cart, 3, true, tracked::add);
			for (int tick = 0; tick < 2; tick++) {
				level.tickNonPassenger(cart);
				tracker.sendChanges();
			}
			helper.assertTrue(tracked.stream().anyMatch(ClientboundMoveEntityPacket.class::isInstance)
					&& tracked.stream().noneMatch(ClientboundTeleportEntityPacket.class::isInstance),
					"Fixture: a rolling cart's steps should be tracked as moves: " + tracked);

			UUID field = TimeFlowFields.add(level.getServer(), field(level, 4.0F, cart));
			try {
				double before = cart.getX();
				level.tickNonPassenger(cart);
				tracker.sendChanges();
				helper.assertTrue(cart.getX() - before > 0.8, "Fixture: the field cart did not take its four steps");
				helper.assertTrue(wire.sent.size() == 2 && wire.sent.get(0) instanceof TrTimeFlowVehiclePacket entered
						&& entered.entityId() == cart.getId() && entered.rate() == 4.0F
						&& wire.sent.get(1) instanceof TrTimeFlowVehiclePosePacket pose && isPoseOf(pose, cart)
						&& !pose.relocated(), "The first field tick did not announce the cart and then its pose: " + wire.sent);

				// Someone who comes to see the cart later hears of the field then.
				wire.sent.clear();
				NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(late.player, cart));
				helper.assertTrue(wire.sent.size() == 1 && wire.toPlayer == late.player
						&& wire.sent.getFirst() instanceof TrTimeFlowVehiclePacket told && told.entityId() == cart.getId()
						&& told.rate() == 4.0F, "A new tracker was not told of the field cart: " + wire.sent);

				// A push within reach is glided over, however far the cart's own four steps take it then; a teleport
				// is not.
				wire.sent.clear();
				cart.setPos(cart.getX() + 7.5, cart.getY(), cart.getZ());
				level.tickNonPassenger(cart);
				tracker.sendChanges();
				helper.assertTrue(wire.sent.size() == 1 && wire.sent.getFirst() instanceof TrTimeFlowVehiclePosePacket near
						&& !near.relocated() && isPoseOf(near, cart), "A nudged cart was not streamed as moving: " + wire.sent);
				wire.sent.clear();
				cart.setPos(cart.getX() + 8.4, cart.getY(), cart.getZ());
				level.tickNonPassenger(cart);
				tracker.sendChanges();
				helper.assertTrue(wire.sent.size() == 1 && wire.sent.getFirst() instanceof TrTimeFlowVehiclePosePacket far
						&& far.relocated() && isPoseOf(far, cart), "A teleported cart was not marked as placed: " + wire.sent);
				wire.sent.clear();
				level.tickNonPassenger(cart);
				tracker.sendChanges();
				helper.assertTrue(wire.sent.size() == 1 && wire.sent.getFirst() instanceof TrTimeFlowVehiclePosePacket on
						&& !on.relocated(), "The tick after a teleport was marked as one too: " + wire.sent);
				// The tracker sends the cart's place once more, so that its next step is a short one by vanilla's count.
				for (int pass = 0; pass < 3; pass++) {
					tracker.sendChanges();
				}
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
			}

			wire.sent.clear();
			level.tickNonPassenger(cart);
			helper.assertTrue(wire.sent.size() == 1 && wire.sent.getFirst() instanceof TrTimeFlowVehiclePacket released
					&& !released.isMoved() && released.handoff() == null && Float.isNaN(TimeFlowVehicleSync.announcedRate(cart)),
					"Leaving the field did not release the cart: " + wire.sent);
			// Its clients dropped the tracker's steps while they followed the poses: the next position is a whole one.
			// The server moves this cart on, so its speed is news as ever.
			cart.setDeltaMovement(0.1, 0, 0);
			tracked.clear();
			for (int pass = 0; pass < 3; pass++) {
				tracker.sendChanges();
			}
			helper.assertTrue(startsWithWholePosition(tracked), "The tracker did not place the cart after the field: " + tracked);
			helper.assertTrue(tracked.stream().anyMatch(ClientboundSetEntityMotionPacket.class::isInstance),
					"The tracker kept the speed of a cart the server moves on to itself: " + tracked);

			// A cart that leaves the level in a field is forgotten with it.
			UUID again = TimeFlowFields.add(level.getServer(), field(level, 2.0F, cart));
			try {
				level.tickNonPassenger(cart);
				helper.assertTrue(TimeFlowVehicleSync.announcedRate(cart) == 2.0F, "Fixture: the cart is not in the field");
				cart.discard();
				helper.assertTrue(Float.isNaN(TimeFlowVehicleSync.announcedRate(cart)), "A removed cart stayed announced");
			}
			finally {
				TimeFlowFields.remove(level.getServer(), again);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowVehiclePacketsSurviveTheWire(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		TrTimeFlowVehiclePacket.Handler vehicles = new TrTimeFlowVehiclePacket.Handler(JojoMod.resLoc("timeflow_vehicle"));
		TimeFlowPlayback.Handoff handoff = new TimeFlowPlayback.Handoff(1.5, -2.25, 3.125, 271.5F, 0.4, -0.05, -0.3, -1.75F);
		for (TrTimeFlowVehiclePacket packet : List.of(TrTimeFlowVehiclePacket.moved(7, TimeFlowFields.MIN_RATE),
				TrTimeFlowVehiclePacket.moved(1 << 20, 8.0F), TrTimeFlowVehiclePacket.released(7, null),
				TrTimeFlowVehiclePacket.released(9, handoff))) {
			RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
			try {
				vehicles.encode(packet, wire);
				TrTimeFlowVehiclePacket read = vehicles.decode(wire);
				helper.assertTrue(read.equals(packet) && wire.readableBytes() == 0, "The wire changed " + packet + " into " + read);
			}
			finally {
				wire.release();
			}
		}
		helper.assertTrue(TrTimeFlowVehiclePacket.moved(1, 4.0F).isMoved() && !TrTimeFlowVehiclePacket.released(1, null).isMoved()
				&& !TrTimeFlowVehiclePacket.moved(1, 0.0F).isMoved() && !TrTimeFlowVehiclePacket.moved(1, 100.0F).isMoved()
				&& !TrTimeFlowVehiclePacket.moved(1, Float.POSITIVE_INFINITY).isMoved(),
				"A rate no field has was read as a field's");

		TrTimeFlowVehiclePosePacket pose = new TrTimeFlowVehiclePosePacket(123456, 10.5, 64.0625, -3.75, 90.0F, -5.0F, true);
		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
		try {
			TrTimeFlowVehiclePosePacket.Handler.STREAM_CODEC.encode(wire, pose);
			TrTimeFlowVehiclePosePacket read = TrTimeFlowVehiclePosePacket.Handler.STREAM_CODEC.decode(wire);
			helper.assertTrue(read.equals(pose) && wire.readableBytes() == 0 && read.isValid(),
					"The wire changed " + pose + " into " + read);
		}
		finally {
			wire.release();
		}
		helper.assertTrue(!new TrTimeFlowVehiclePosePacket(1, Double.NaN, 0, 0, 0, 0, false).isValid()
				&& !new TrTimeFlowVehiclePosePacket(1, 0, 0, 0, Float.POSITIVE_INFINITY, 0, false).isValid()
				&& !new TimeFlowPlayback.Handoff(0, 0, 0, 0, Double.NaN, 0, 0, 0).isValid(),
				"A pose that is no pose was taken for one");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPlaybackKeepsAnEvenPaceAtEveryRate(GameTestHelper helper) {
		helper.assertTrue(TimeFlowPlayback.poseInterval(1.0F) == 1 && TimeFlowPlayback.poseInterval(8.0F) == 1
				&& TimeFlowPlayback.poseInterval(0.5F) == 2 && TimeFlowPlayback.poseInterval(0.3F) == 4
				&& TimeFlowPlayback.poseInterval(0.2F) == 5 && TimeFlowPlayback.poseInterval(0.125F) == 8
				&& TimeFlowPlayback.poseInterval(TimeFlowFields.MIN_RATE) == 40 && TimeFlowPlayback.poseInterval(Float.NaN) == 1,
				"The ticks between two poses are wrong");
		helper.assertTrue(TimeFlowPlayback.lerpSteps(4.0F, true) == 2 && TimeFlowPlayback.lerpSteps(4.0F, false) == 3
				&& TimeFlowPlayback.lerpSteps(0.25F, true) == 5 && TimeFlowPlayback.lerpSteps(0.25F, false) == 6,
				"The steps a pose is approached over are wrong");
		helper.assertTrue(TimeFlowPlayback.turn(350.0F, 10.0F) == 20.0F && TimeFlowPlayback.turn(10.0F, 350.0F) == -20.0F
				&& TimeFlowPlayback.turn(0.0F, 180.0F) == -180.0F && TimeFlowPlayback.turn(720.0F, 5.0F) == 5.0F,
				"The shortest turn is wrong");
		helper.assertTrue(!TimeFlowPlayback.isRelocation(8.0, 0.0, 0.0) && TimeFlowPlayback.isRelocation(8.0, 0.1, 0.0)
				&& TimeFlowPlayback.isRelocation(0.0, -9.0, 0.0), "A relocation is not told from a move");
		// The server's steps, which the simulation repeats in plain arithmetic.
		for (float rate : TimeFlowPlaybackSimulation.rates()) {
			for (long time = 0; time < 200; time++) {
				helper.assertTrue(TimeFlowPlaybackSimulation.stepsAt(time, rate) == LevelTickRateState.stepsAt(time, rate, 1),
						"The simulation steps differently from the server at rate " + rate + ", tick " + time);
			}
		}
		String fault = TimeFlowPlaybackSimulation.check();
		helper.assertTrue(fault == null, String.valueOf(fault));

		// Rate 1 with no fraction is vanilla's own frame; a use that advanced 4 or a quarter spreads that over its frames.
		helper.assertTrue(TimeFlowProgress.usePartialTick(0.0, 1.0F, 0.37F) == 0.37F
				&& Math.abs(TimeFlowProgress.drawnUseTicks(8, TimeFlowProgress.usePartialTick(0.0, 4.0F, 0.0F)) - 4.0) < EPS
				&& Math.abs(TimeFlowProgress.drawnUseTicks(8, TimeFlowProgress.usePartialTick(0.0, 4.0F, 1.0F)) - 8.0) < EPS
				&& Math.abs(TimeFlowProgress.drawnUseTicks(2, TimeFlowProgress.usePartialTick(0.75, 0.25F, 0.5F)) - 2.625) < EPS,
				"The drawn item use is wrong");
		helper.succeed();
	}

	private static boolean isPoseOf(TrTimeFlowVehiclePosePacket pose, Entity vehicle) {
		return pose.entityId() == vehicle.getId() && pose.x() == vehicle.getX() && pose.y() == vehicle.getY()
				&& pose.z() == vehicle.getZ() && pose.yRot() == vehicle.getYRot() && pose.xRot() == vehicle.getXRot();
	}

	/** Whether the first position among a tracker's packets is a whole one, not a step from the last. */
	private static boolean startsWithWholePosition(List<Packet<?>> tracked) {
		for (Packet<?> packet : tracked) {
			if (packet instanceof ClientboundTeleportEntityPacket) {
				return true;
			}
			if (packet instanceof ClientboundMoveEntityPacket) {
				return false;
			}
		}
		return false;
	}

	private static TimeFlowFields.Field field(ServerLevel level, float rate, Entity vehicle) {
		return new TimeFlowFields.Field(JojoMod.resLoc("gametest_vehicle_sync"),
				TimeFlowFields.Scope.dimension(level.dimension()), rate, entity -> entity == vehicle);
	}

	private static ServerboundMoveVehiclePacket vehicleMove(Vec3 target, float yaw) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buf.writeDouble(target.x);
			buf.writeDouble(target.y);
			buf.writeDouble(target.z);
			buf.writeFloat(yaw);
			buf.writeFloat(0);
			return ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buf);
		}
		finally {
			buf.release();
		}
	}

	/** Records what the time-flow syncs send, in place of the network, until closed. */
	static final class Wire implements TimeFlowVehicleSync.Transport, AutoCloseable {
		private final TimeFlowVehicleSync.Transport network;
		final List<CustomPacketPayload> sent = new ArrayList<>();
		private final List<Entity> trackedVehicles = new ArrayList<>();
		ServerPlayer toPlayer;

		Wire() {
			network = TimeFlowVehicleSync.swapTransport(this);
		}

		@Override
		public void toTrackers(Entity vehicle, CustomPacketPayload payload) {
			sent.add(payload);
			trackedVehicles.add(vehicle);
		}

		@Override
		public void toPlayer(ServerPlayer player, CustomPacketPayload payload) {
			sent.add(payload);
			toPlayer = player;
		}

		long toTrackersOf(Entity vehicle) {
			return trackedVehicles.stream().filter(tracked -> tracked == vehicle).count();
		}

		@Override
		public void close() {
			TimeFlowVehicleSync.swapTransport(network);
		}
	}

	static final class Scene implements AutoCloseable {
		private static final int BLOCK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

		private final GameTestHelper helper;
		private final ServerLevel level;
		private final LinkedHashMap<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		private final List<Entity> entities = new ArrayList<>();

		Scene(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
		}

		void set(BlockPos pos, BlockState state) {
			blocks.putIfAbsent(pos, level.getBlockState(pos));
			level.setBlock(pos, state, BLOCK_FLAGS);
		}

		<T extends Entity> T spawn(EntityType<T> type, Vec3 position) {
			T entity = Objects.requireNonNull(type.create(level));
			entity.setPos(position);
			return add(entity);
		}

		<T extends Entity> T add(T entity) {
			entities.add(entity);
			helper.assertTrue(level.addFreshEntity(entity), "Fixture: failed to spawn " + entity.getType());
			return entity;
		}

		@Override
		public void close() {
			entities.forEach(Entity::discard);
			blocks.reversed().forEach((pos, state) -> level.setBlock(pos, state, BLOCK_FLAGS));
		}
	}

	/** A server player with a connection that records what it is sent. */
	static final class Driver implements AutoCloseable {
		final ServerPlayer player;
		final List<Packet<?>> outbound = new ArrayList<>();
		private final EmbeddedChannel channel;

		Driver(ServerLevel level) {
			player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "TimeFlowDriver"),
					ClientInformation.createDefault());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			channel = new EmbeddedChannel(connection);
			player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
				@Override
				public void send(Packet<?> packet, PacketSendListener listener) {
					outbound.add(packet);
				}
			};
		}

		void mount(GameTestHelper helper, Boat boat) {
			player.setPos(boat.position());
			helper.assertTrue(helper.getLevel().addFreshEntity(player) && player.startRiding(boat, true),
					"Fixture: could not mount the driver");
			ClientboundPlayerPositionPacket correction = outbound.reversed().stream()
					.filter(ClientboundPlayerPositionPacket.class::isInstance)
					.map(ClientboundPlayerPositionPacket.class::cast).findFirst().orElseThrow();
			player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(correction.getId()));
			player.connection.tick();
		}

		@Override
		public void close() {
			player.discard();
			channel.finishAndReleaseAll();
		}
	}
}
