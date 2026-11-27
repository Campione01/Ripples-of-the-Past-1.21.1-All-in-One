package rotp.core.subsystems.timestop;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import rotp.core.JojoModConfig;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.customobjects.RoadRollerEntity;
import rotp.core.init.ModDataAttachmentTypes;

/** The rider-specific vehicle exceptions to the ordinary entity freeze. */
public final class TimeStopVehicles {
	public enum Mode {
		DONOR_SPECIALS,
		LEGACY_FROZEN,
		CONTROLLED_MOUNTS
	}

	private TimeStopVehicles() {}

	public static boolean canMoveOnServer(TimeStopState state, Entity vehicle) {
		if (!vehicle.isVehicle() || Boolean.FALSE.equals(state.absoluteServerMovement(vehicle))) {
			return false;
		}
		Mode mode = JojoModConfig.getCommonConfigInstance(false).ownerVehicleMode.get();
		if (vehicle instanceof RoadRollerEntity) {
			// 1.16 RoadRollerEntity.canUpdate inherits the first rider's ability to update.
			Entity rider = vehicle.getFirstPassenger();
            return mode != Mode.LEGACY_FROZEN && rider != null && rider.isAlive()
                    && !state.shouldFreezeWithoutTargetRelease(rider);
		}
		return mode == Mode.CONTROLLED_MOUNTS && hasTimeStopDriver(vehicle, false);
	}

	public static boolean canMoveOnClient(Entity vehicle) {
		if (vehicle instanceof RoadRollerEntity roller) {
			return roller.isMovingWithRiderInStoppedTime();
		}
		return vehicle.isVehicle()
				&& JojoModConfig.getCommonConfigInstance(true).ownerVehicleMode.get() == Mode.CONTROLLED_MOUNTS
				&& hasTimeStopDriver(vehicle, true);
	}

	private static boolean hasTimeStopDriver(Entity vehicle, boolean client) {
		// A stationary seat or a second passenger is no authority to move a vehicle.
		if (vehicle.isPassenger() || vehicle.getPassengers().size() != 1
				|| !(vehicle.getControllingPassenger() instanceof Player driver) || driver.getVehicle() != vehicle) {
			return false;
		}
		ChunkPos chunk = vehicle.chunkPosition();
		return (client ? TimeStopState.getClientMovementStop(driver, chunk) : TimeStopState.getServerMovementStop(driver, chunk)) != null;
	}

	/** Publish before the entity tick and clear an old anchor before the vehicle is allowed to move. */
	public static void beforeServerTick(TimeStopState state, Entity vehicle) {
		if (vehicle instanceof RoadRollerEntity) {
			if (syncRoadRollerMovement(state, vehicle)) {
				state.unfreezeEntity(vehicle);
			}
		}
		else if (vehicle.isVehicle() && state.isTimeStopped(vehicle) && canMoveOnServer(state, vehicle)) {
			state.unfreezeEntity(vehicle);
		}
	}

	/** Also called when a stop starts, so newly tracking clients receive the correct initial flag. */
	public static boolean syncRoadRollerMovement(TimeStopState state, Entity entity) {
		if (!(entity instanceof RoadRollerEntity roller)) {
			return false;
		}
		boolean moving = state.isTimeStopped(roller) && canMoveOnServer(state, roller);
		roller.setMovingWithRiderInStoppedTime(moving);
		return moving;
	}

	public static void onRoadRollerPassengersChanged(RoadRollerEntity roller) {
		if (roller.level() instanceof ServerLevel level && !EntitySimulations.isSimulated(roller)) {
			var attachment = ModDataAttachmentTypes.TIME_STOP.get();
			if (level.hasData(attachment)) {
				TimeStopState state = level.getData(attachment);
				state.repinOrRelease(roller);
				syncRoadRollerMovement(state, roller);
			}
		}
	}

	public static boolean shouldPreserveRoadRollerAge(RoadRollerEntity roller) {
		// The stop can end on a client before its tracking update clears the flag.
		return roller.isMovingWithRiderInStoppedTime() && (!roller.level().isClientSide()
				|| TimeStopState.getClientDisplayInstance(new ChunkPos(roller.blockPosition())).isPresent());
	}
}
