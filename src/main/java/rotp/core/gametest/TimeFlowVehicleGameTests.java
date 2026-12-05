package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFlowVehiclePosePacket;
import rotp.core.subsystems.time.MinecartRailPlayback;
import rotp.core.subsystems.time.TimeFlowPlayback;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowVehicleGameTests {
	private static final String BATCH = "time_flow_vehicles";
	private static final double EPS = 1.0E-6;

	private TimeFlowVehicleGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowBoatSteersOnServerAndHoldsClientPosition(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos water = helper.absolutePos(new BlockPos(1, 20, 1));
		try (Scene scene = new Scene(helper); PacketRider driver = new PacketRider(level)) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 2; z++) {
					BlockPos pos = water.offset(x, 0, z);
					scene.set(pos.below(), Blocks.STONE.defaultBlockState());
					scene.set(pos, Blocks.WATER.defaultBlockState());
				}
			}

			Boat boat = scene.spawn(EntityType.BOAT, Vec3.atBottomCenterOf(water).add(0, 0.75, 0));
			driver.mount(helper, boat);
			helper.assertTrue(boat.getControllingPassenger() == driver.player && !boat.isControlledByLocalInstance(),
					"Fixture: the vanilla boat must have a client-controlled driver");

			Vec3 vanillaStart = boat.position();
			level.tickNonPassenger(boat);
			helper.assertTrue(boat.position().equals(vanillaStart), "A plain occupied boat computed server motion");
			Vec3 vanillaTarget = vanillaStart.add(0, 0, 0.2);
			driver.player.connection.handleMoveVehicle(vehicleMove(vanillaTarget));
			helper.assertTrue(boat.position().distanceTo(vanillaTarget) < EPS,
					"Fixture: the plain boat did not accept ordinary client movement");

			// A field takes a driven boat over at the speed its driver's client had: this one starts from rest.
			driver.player.setKnownMovement(Vec3.ZERO);
			UUID field = addField(level, 4, entity -> entity == boat);
			try {
				Vec3 start = boat.position();
				driver.outbound.clear();
				driver.player.connection.handleMoveVehicle(vehicleMove(start.add(0, 0, 0.25)));
				helper.assertTrue(boat.position().equals(start) && driver.outbound.isEmpty(),
						"The occupied field boat accepted a client pose or replied individually to its echo");

				driver.player.connection.handlePlayerInput(new ServerboundPlayerInputPacket(1, 1, false, false));
				int driverAge = driver.player.tickCount;
				int boatAge = boat.tickCount;
				boat.setHurtTime(5);
				level.tickNonPassenger(boat);
				Vec3 move = boat.position().subtract(start);
				helper.assertTrue(move.z > 0.3 && move.z < 0.5 && boat.getYRot() < -5,
						"Expected four native rowing steps and a left turn, got " + move + " and yaw " + boat.getYRot());
				helper.assertTrue(boat.tickCount == boatAge + 1 && boat.getHurtTime() == 4
						&& driver.player.tickCount == driverAge + 1 && driver.player.getVehicle() == boat
						&& horizontalDistance(driver.player.position(), boat.position()) < EPS,
						"The boat or its passenger ran on an accelerated bookkeeping clock");

				List<ClientboundMoveVehiclePacket> poses = driver.outbound.stream()
						.filter(ClientboundMoveVehiclePacket.class::isInstance)
						.map(ClientboundMoveVehiclePacket.class::cast).toList();
				helper.assertTrue(poses.size() == 1, "The server did not send exactly one authoritative boat pose");
				ClientboundMoveVehiclePacket pose = poses.getFirst();
				helper.assertTrue(boat.position().distanceTo(new Vec3(pose.getX(), pose.getY(), pose.getZ())) < EPS
						&& pose.getYRot() == boat.getYRot(), "The correction did not contain the simulated boat pose");
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
			}

			float riderYaw = driver.player.getYRot();
			level.tickNonPassenger(boat);
			helper.assertTrue(driver.player.getYRot() == riderYaw, "The plain server retained field steering inertia");
			driver.player.connection.tick();
			Vec3 resumedTarget = boat.position().add(0, 0, 0.2);
			driver.player.connection.handleMoveVehicle(vehicleMove(resumedTarget));
			helper.assertTrue(boat.position().distanceTo(resumedTarget) < EPS,
					"Removing the field failed to restore native boat packet movement");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowMinecartsFollowRailsWithAndWithoutPassengers(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos startRail = helper.absolutePos(new BlockPos(1, 20, 1));
		Map<BlockPos, RailShape> track = Map.of(
				startRail.west(), RailShape.EAST_WEST,
				startRail, RailShape.EAST_WEST,
				startRail.east(), RailShape.SOUTH_WEST,
				startRail.east().south(), RailShape.NORTH_SOUTH,
				startRail.east().south(2), RailShape.NORTH_SOUTH);
		try (Scene scene = new Scene(helper)) {
			track.keySet().forEach(pos -> scene.set(pos.below(), Blocks.STONE.defaultBlockState()));
			track.forEach(scene::rail);
			track.forEach(scene::rail);
			track.forEach((pos, shape) -> helper.assertTrue(level.getBlockState(pos).getValue(RailBlock.SHAPE) == shape,
					"Fixture: track changed shape at " + pos));

			Vec3 start = Vec3.atBottomCenterOf(startRail).add(0.35, 0.0625, 0);
			checkMinecart(helper, scene, start, startRail.east().south(), true);
			checkMinecart(helper, scene, start, startRail.east().south(), false);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowPoweredMinecartsStayOnTheSameTurnRiddenOrEmpty(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos startRail = helper.absolutePos(new BlockPos(1, 20, 1));
		BlockPos turn = startRail.offset(31, 1, 0);
		Map<BlockPos, BlockState> track = new LinkedHashMap<>();
		for (int x = -1; x < 11; x++) {
			track.put(startRail.east(x), poweredRail(RailShape.EAST_WEST));
		}
		track.put(startRail.east(11), poweredRail(RailShape.ASCENDING_EAST));
		for (int x = 12; x < 31; x++) {
			track.put(startRail.offset(x, 1, 0), poweredRail(RailShape.EAST_WEST));
		}
		track.put(turn, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.SOUTH_WEST));
		for (int z = 1; z < 7; z++) {
			track.put(turn.south(z), poweredRail(RailShape.NORTH_SOUTH));
		}
		track.put(turn.south(7).below(), poweredRail(RailShape.ASCENDING_NORTH));
		for (int z = 8; z <= 16; z++) {
			track.put(turn.south(z).below(), poweredRail(RailShape.NORTH_SOUTH));
		}

		try (Scene scene = new Scene(helper)) {
			scene.set(turn.south(17).below(), Blocks.SMOOTH_STONE.defaultBlockState());
			track.forEach((pos, state) -> scene.set(pos.below(),
					state.is(Blocks.POWERED_RAIL) ? Blocks.REDSTONE_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState()));
			track.forEach(scene::set);
			track.forEach(scene::set);
			track.forEach((pos, state) -> helper.assertTrue(level.getBlockState(pos).equals(state),
					"Fixture: powered track changed at " + pos + " to " + level.getBlockState(pos)));

			Vec3 start = Vec3.atBottomCenterOf(startRail).add(0, 0.1, 0);
			checkPoweredTurn(helper, scene, start, turn, false);
			checkPoweredTurn(helper, scene, start, turn, true);
		}
		helper.succeed();
	}

	private static BlockState poweredRail(RailShape shape) {
		return Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE, shape)
				.setValue(PoweredRailBlock.POWERED, true);
	}

	private static void checkPoweredTurn(GameTestHelper helper, Scene scene, Vec3 start, BlockPos turn, boolean occupied) {
		ServerLevel level = helper.getLevel();
		Minecart cart = scene.spawn(EntityType.MINECART, start);
		try (PacketRider rider = occupied ? new PacketRider(level) : null; var wire = new TimeFlowVehicleSyncGameTests.Wire()) {
			if (rider != null) {
				rider.mount(helper, cart);
				helper.assertTrue(cart.getFirstPassenger() == rider.player && cart.getControllingPassenger() == null,
						"Fixture: the passenger must ride a server-controlled cart");
			}
			cart.setDeltaMovement(0.4, 0, 0);
			ChunkPos center = new ChunkPos(BlockPos.containing(start).offset(16, 0, 8));
			UUID field = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(JojoMod.resLoc("gametest_time_flow_vehicle"),
					TimeFlowFields.Scope.area(level.dimension(), center, 1), 4.0F,
					entity -> entity == cart || rider != null && entity == rider.player));
			String label = occupied ? "Ridden ×4 minecart" : "Empty ×4 minecart";
			TrTimeFlowVehiclePosePacket approach = null;
			TrTimeFlowVehiclePosePacket southbound = null;
			double farthest = start.z;
			try {
				for (int tick = 0; tick < 60; tick++) {
					Vec3 before = cart.position();
					level.tickNonPassenger(cart);
					Vec3 after = cart.position();
					var pose = wire.sent.stream().filter(TrTimeFlowVehiclePosePacket.class::isInstance)
							.map(TrTimeFlowVehiclePosePacket.class::cast).findFirst().orElse(null);
					wire.sent.clear();
					if (pose != null && after.x < turn.getX() - 2.0 && after.x > turn.getX() - 5.0) {
						approach = pose;
					}
					if (pose != null && southbound == null && after.z > turn.getZ() + 2.0) {
						southbound = pose;
					}
					helper.assertTrue(cart.isOnRails() && cart.getPos(after.x, after.y, after.z) != null,
							label + " left the rail at step " + tick + ": " + before + " → " + after);
					if (after.z < before.z - 0.125) {
						// A single accelerated tick can reach the bumper and begin the return.
						helper.assertTrue(farthest >= turn.getZ() + 15.0 && approach != null && southbound != null,
								label + " reversed before the powered end stop: " + before + " → " + after);
						JojoMod.LOGGER.info("US-D19 {} only reversed at the end stop, after z={}", label, farthest - turn.getZ());
						if (occupied) {
							checkRiddenTurnPlayback(helper, cart, approach, southbound);
						}
						return;
					}
					farthest = Math.max(farthest, after.z);
					helper.assertTrue(after.x >= before.x - 0.125,
							label + " reversed before the turn: " + before + " → " + after);
					if (rider != null) {
						helper.assertTrue(rider.player.getVehicle() == cart
								&& horizontalDistance(rider.player.position(), after) < EPS,
								"Ridden ×4 minecart left its passenger behind at step " + tick);
					}
					if (after.z >= turn.getZ() + 9.0) {
						helper.assertTrue(Math.abs(after.x - turn.getX() - 0.5) < EPS && after.y < turn.getY(),
								label + " did not stay on the lower southbound rail: " + after);
					}
				}
				helper.fail(label + " did not complete the course: " + cart.position());
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
			}
		}
		finally {
			cart.discard();
		}
	}

	private static void checkRiddenTurnPlayback(GameTestHelper helper, Minecart cart, TrTimeFlowVehiclePosePacket approach,
			TrTimeFlowVehiclePosePacket southbound) {
		// Replay the gap when several server poses arrive before the passenger's client ticks again.
		Vec3 lastShown = new Vec3(approach.x(), approach.y(), approach.z());
		Vec3 received = new Vec3(southbound.x(), southbound.y(), southbound.z());
		helper.assertTrue(!southbound.relocated() && cart.getPos(lastShown.x, lastShown.y, lastShown.z) != null
				&& cart.getPos(received.x, received.y, received.z) != null,
				"Fixture: both positions for the delayed playback must come from the powered track");
		Vec3 shown;
		if (MinecartRailPlayback.wouldCutTrack(cart.level(), lastShown, southbound, 4.0F)) {
			Entity passenger = Objects.requireNonNull(cart.getFirstPassenger());
			cart.setPos(lastShown);
			cart.setOldPosAndRot();
			cart.positionRider(passenger);
			passenger.setOldPosAndRot();
			MinecartRailPlayback.placeAtRailPose(cart, southbound);
			shown = cart.position();
			helper.assertTrue(shown.equals(received) && cart.getPosition(0.0F).equals(received)
					&& horizontalDistance(passenger.getPosition(0.0F), received) < EPS
					&& passenger.getPosition(0.0F).equals(passenger.position()),
					"Minecart resync left a frame of off-track interpolation for the cart or its passenger");
		}
		else {
			shown = lastShown.lerp(received, 1.0 / TimeFlowPlayback.lerpSteps(4.0F, false));
		}
		helper.assertTrue(cart.getPos(shown.x, shown.y, shown.z) != null,
				"Ridden ×4 minecart playback cut the corner: " + lastShown + " → " + shown + " toward " + received);
		helper.assertTrue(!MinecartRailPlayback.wouldCutTrack(cart.level(), received.add(0, 0, -0.25), southbound, 4.0F)
				&& !MinecartRailPlayback.wouldCutTrack(cart.level(), lastShown, southbound, 0.25F),
				"Minecart playback must still interpolate on straight rails and at slow rates");
	}


	private static void checkMinecart(GameTestHelper helper, Scene scene, Vec3 start, BlockPos exit, boolean occupied) {
		ServerLevel level = helper.getLevel();
		Minecart cart = scene.spawn(EntityType.MINECART, start);
		Player rider = occupied ? GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL) : null;
		try {
			if (rider != null) {
				rider.setPos(start);
				helper.assertTrue(rider.startRiding(cart, true) && cart.getFirstPassenger() == rider
						&& cart.getControllingPassenger() == null, "Fixture: the minecart should be server-controlled");
			}
			cart.setDeltaMovement(0.7, 0, 0);
			level.tickNonPassenger(cart);
			Vec3 vanillaMove = cart.position().subtract(start);
			helper.assertTrue(vanillaMove.x > 0.3 && vanillaMove.x < 0.5 && Math.abs(vanillaMove.z) < EPS,
					"Fixture: an ordinary cart did not take one eastbound rail step " + vanillaMove);

			cart.setPos(start);
			cart.setDeltaMovement(0.7, 0, 0);
			cart.setHurtTime(5);
			int cartAge = cart.tickCount;
			int riderAge = rider == null ? 0 : rider.tickCount;
			UUID field = addField(level, 4, entity -> entity == cart);
			try {
				level.tickNonPassenger(cart);
				helper.assertTrue(cart.getZ() - start.z > 0.7 && cart.getCurrentRailPosition().equals(exit)
						&& Math.abs(cart.getX() - exit.getX() - 0.5) < EPS,
						"The " + (occupied ? "ridden" : "empty") + " cart failed to follow the accelerated curve: "
								+ cart.position());
				helper.assertTrue(cart.getHurtTime() == 4 && cart.tickCount == cartAge + 1,
						"The cart's hull age or hurt timer accelerated with its movement");
				if (rider != null) {
					helper.assertTrue(rider.getVehicle() == cart && rider.tickCount == riderAge + 1
							&& horizontalDistance(rider.position(), cart.position()) < EPS,
							"The rider did not advance exactly one tick to the cart's final rail position");
				}
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
			}
		}
		finally {
			if (rider != null) {
				rider.discard();
			}
			cart.discard();
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowSlowsAndSpeedsEmptyVehicles(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// A half-rate field waits on an even game tick.
		helper.runAfterDelay(2 - Math.floorMod(level.getGameTime(), 2L), () -> {
			helper.assertTrue(level.getGameTime() % 2L == 0L, "Fixture: expected the waiting half-rate tick");
			Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 20, 1)));
			try (Scene scene = new Scene(helper)) {
				Boat boat = scene.spawn(EntityType.BOAT, start);
				Minecart cart = scene.spawn(EntityType.MINECART, start.add(0, 4, 0));
				checkEmptyVehicleRates(helper, boat);
				checkEmptyVehicleRates(helper, cart);
			}
			helper.succeed();
		});
	}

	private static void checkEmptyVehicleRates(GameTestHelper helper, Entity vehicle) {
		ServerLevel level = helper.getLevel();
		vehicle.setNoGravity(true);
		Vec3 start = vehicle.position();
		Vec3 motion = new Vec3(0.3, 0, 0);
		vehicle.setDeltaMovement(motion);
		level.tickNonPassenger(vehicle);
		double baseline = vehicle.getX() - start.x;
		helper.assertTrue(baseline > 0.2 && baseline < 0.35 && !vehicle.isVehicle(),
				"Fixture: expected one vanilla step of an empty vehicle");

		vehicle.setPos(start);
		vehicle.setDeltaMovement(motion);
		int age = vehicle.tickCount;
		UUID field = addField(level, 0.5F, entity -> entity == vehicle);
		try {
			level.tickNonPassenger(vehicle);
			helper.assertTrue(vehicle.position().equals(start) && vehicle.getDeltaMovement().equals(motion)
					&& vehicle.tickCount == age + 1, "The slow field did not hold only the empty vehicle's motion");
			TimeFlowFields.update(level.getServer(), field, field(level, 4, entity -> entity == vehicle));
			level.tickNonPassenger(vehicle);
			helper.assertTrue(vehicle.getX() - start.x > baseline * 3 && vehicle.tickCount == age + 2,
					"The fast field did not advance empty vehicle motion without extra vehicle ticks");
		}
		finally {
			TimeFlowFields.remove(level.getServer(), field);
		}
	}

	private static double horizontalDistance(Vec3 first, Vec3 second) {
		return Math.hypot(first.x - second.x, first.z - second.z);
	}

	private static UUID addField(ServerLevel level, float rate, Predicate<Entity> affects) {
		return TimeFlowFields.add(level.getServer(), field(level, rate, affects));
	}

	private static TimeFlowFields.Field field(ServerLevel level, float rate, Predicate<Entity> affects) {
		return new TimeFlowFields.Field(JojoMod.resLoc("gametest_time_flow_vehicle"),
				TimeFlowFields.Scope.dimension(level.dimension()), rate, affects);
	}

	private static ServerboundMoveVehiclePacket vehicleMove(Vec3 target) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buf.writeDouble(target.x);
			buf.writeDouble(target.y);
			buf.writeDouble(target.z);
			buf.writeFloat(0);
			buf.writeFloat(0);
			return ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buf);
		}
		finally {
			buf.release();
		}
	}

	private static final class Scene implements AutoCloseable {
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

		void rail(BlockPos pos, RailShape shape) {
			set(pos, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape));
		}

		<T extends Entity> T spawn(EntityType<T> type, Vec3 position) {
			T entity = Objects.requireNonNull(type.create(level));
			entity.setPos(position);
			entities.add(entity);
			helper.assertTrue(level.addFreshEntity(entity), "Fixture: failed to spawn " + type);
			return entity;
		}

		@Override
		public void close() {
			entities.forEach(Entity::discard);
			blocks.reversed().forEach((pos, state) -> level.setBlock(pos, state, BLOCK_FLAGS));
		}
	}

	private static final class PacketRider implements AutoCloseable {
		private final ServerPlayer player;
		private final List<Packet<?>> outbound = new ArrayList<>();
		private final EmbeddedChannel channel;

		PacketRider(ServerLevel level) {
			player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "TimeFlowRider"),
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

		void mount(GameTestHelper helper, Entity vehicle) {
			player.setPos(vehicle.position());
			helper.assertTrue(helper.getLevel().addFreshEntity(player) && player.startRiding(vehicle, true),
					"Fixture: could not mount the packet player");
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
