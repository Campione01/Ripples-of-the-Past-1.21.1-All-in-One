package rotp.core.gametest;

import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Driver;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Scene;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Wire;
import rotp.core.network.s2c.TrTimeFlowVehiclePosePacket;

/**
 * A boat rowed at full speed into a field at a quarter: the driver's client rows on at its own speed until it hears of
 * the field, a tick or two later. The server starts the field's motion from where that client has got to, so that the
 * slow pose stream is ahead of it and its boat glides on, and does not stop at the edge and slip back.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowBoatEntryGameTests {
	private static final double ROW = 0.4;

	private TimeFlowBoatEntryGameTests() {}

	@GameTest(template = "empty", batch = "time_flow_boat_entry", timeoutTicks = 60)
	public static void timeFlowSlowFieldStartsFromTheDriversPosesInFlight(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// The field comes in a tick whose next three take no step at a quarter: the first step is the fourth.
		helper.runAfterDelay(4 + 3 - Math.floorMod(level.getGameTime(), 4L), () -> {
			helper.assertTrue(level.getGameTime() % 4L == 3L, "Fixture: expected the tick before three waiting ones");
			Scene scene = new Scene(helper);
			Driver driver = new Driver(level);
			Wire wire = new Wire();
			UUID[] field = { null };
			Runnable close = () -> {
				if (field[0] != null) {
					TimeFlowFields.remove(level.getServer(), field[0]);
				}
				wire.close();
				driver.close();
				scene.close();
			};
			try {
				BlockPos water = helper.absolutePos(new BlockPos(1, 20, 1));
				for (int x = -2; x <= 2; x++) {
					for (int z = -2; z <= 24; z++) {
						scene.set(water.offset(x, -1, z), Blocks.STONE.defaultBlockState());
						scene.set(water.offset(x, 0, z), Blocks.WATER.defaultBlockState());
					}
				}
				Boat boat = scene.spawn(EntityType.BOAT, Vec3.atBottomCenterOf(water).add(0, 0.75, 0));
				driver.mount(helper, boat);
				// The driver's client rows at full speed: a pose every tick, ROW apart.
				for (int stroke = 0; stroke < 3; stroke++) {
					level.tickNonPassenger(boat);
					driver.player.connection.handleMoveVehicle(vehicleMove(boat.position().add(0, 0, ROW)));
				}
				field[0] = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(JojoMod.resLoc("gametest_boat_entry"),
						TimeFlowFields.Scope.dimension(level.dimension()), 0.25F, entity -> entity == boat));
			}
			catch (RuntimeException | Error failure) {
				close.run();
				throw failure;
			}
			helper.runAfterDelay(1, () -> {
				try {
					// The level has taken the boat over, without a step: it announced the boat and where it took it over.
					Boat boat = (Boat) driver.player.getVehicle();
					helper.assertTrue(boat != null && wire.sent.stream().filter(TrTimeFlowVehiclePosePacket.class::isInstance)
							.count() == 1, "Fixture: the field did not take the boat over as expected: " + wire.sent);
					wire.sent.clear();
					// The driver's pose of this tick is on its way.
					Vec3 inFlight = boat.position().add(0, 0, ROW);
					driver.player.connection.handleMoveVehicle(vehicleMove(inFlight));
					// Vanilla's check on a vehicle's move still holds: a leap is refused.
					Vec3 leap = inFlight.add(0, 0, 30.0);
					driver.player.connection.handleMoveVehicle(vehicleMove(leap));
					helper.assertTrue(boat.position().distanceTo(leap) > 10.0,
							"A driver's pose that leapt thirty blocks was taken: " + boat.position());
					helper.runAfterDelay(3, () -> {
						try {
							helper.assertTrue(wire.sent.stream().anyMatch(TrTimeFlowVehiclePosePacket.class::isInstance),
									"Fixture: the field took no step in four ticks: " + wire.sent);
							// The pose it sent of its first step.
							double ahead = boat.getZ() - inFlight.z;
							helper.assertTrue(ahead > ROW / 2.0, "The slow field's first pose is " + ahead
									+ " ahead of where the driver's client had rowed to before it heard of the field: "
									+ "the client stands still until the server catches up");
							// From the field's own first step on, the server moves the boat: a pose is the client's echo,
							// even a small one that vanilla's checks, counted from this tick, would let through.
							Vec3 stepped = boat.position();
							driver.player.connection.tick();
							driver.player.connection.handleMoveVehicle(vehicleMove(stepped.add(0, 0, 0.05)));
							helper.assertTrue(boat.position().equals(stepped),
									"A driver's pose moved the boat after the field had stepped it");
						}
						finally {
							close.run();
						}
						helper.succeed();
					});
				}
				catch (RuntimeException | Error failure) {
					close.run();
					throw failure;
				}
			});
		});
	}

	private static ServerboundMoveVehiclePacket vehicleMove(Vec3 target) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buf.writeDouble(target.x);
			buf.writeDouble(target.y);
			buf.writeDouble(target.z);
			buf.writeFloat(0.0F);
			buf.writeFloat(0.0F);
			return ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buf);
		}
		finally {
			buf.release();
		}
	}
}
