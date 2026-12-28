package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.subsystems.timestop.TimeStopState;

/** Supplies the server motion steps shared by boats and minecarts. */
@ApiStatus.Internal
public final class TimeFlowVehicles {
	private TimeFlowVehicles() {}

	/**
	 * Implemented by Boat. A field below rate 1 that takes a driven boat over starts from the last pose its driver's
	 * client sent, but that client went on rowing at its own speed until it heard of the field: its poses of those
	 * ticks are on their way. Dropped, they would leave the client a step or more ahead of the slow pose stream, to stop
	 * there and slip back until the server caught up. So they count, with vanilla's checks, until the boat has taken a
	 * step of the field's own.
	 */
	public interface DriverPoses {
		boolean jojo_ripples$takesDriverPose();
	}

	/** Whether the driver's pose of this field vehicle is dropped: the server moves it. */
	public static boolean dropsDriverPose(Entity vehicle) {
		return !Float.isNaN(motionRate(vehicle))
				&& !(vehicle instanceof DriverPoses poses && poses.jojo_ripples$takesDriverPose());
	}

	public static float motionRate(Entity vehicle) {
		if (!(vehicle.level() instanceof ServerLevel level) || vehicle.isPassenger()) {
			return EntityTimeRates.NO_RATE;
		}
		float personal = EntityTimeRates.personalRate(vehicle);
		boolean draining = LevelTickRateState.owesMotion(level, vehicle);
		if (!draining && personal == 1.0F && !TimeFlowFields.hasFields(level.getServer())) return EntityTimeRates.NO_RATE;
		float rate = EntityTimeRates.fieldRate(EntityTimeRates.Channel.ENTITY_TICK, vehicle);
		rate = PersonalTime.combine(Float.isNaN(rate) ? 1.0F : rate, personal);
		// Keep server control for the last unpaid motion steps. Hand back on the next ordinary tick.
		return rate == 1.0F && !draining || TimeStopState.shouldFreezeOnServer(vehicle)
				? EntityTimeRates.NO_RATE : rate;
	}

	public static int steps(ServerLevel level, float rate) {
		return Float.isNaN(rate) ? 1 : LevelTickRateState.stepsAt(level.getGameTime(), rate, 1);
	}

	public static int steps(ServerLevel level, Entity vehicle, float rate) {
		int steps = steps(level, rate);
		if (steps == 0 || Float.isNaN(rate)) return steps;
		return 1 + LevelTickRateState.extraMotionSteps(level, vehicle, steps - 1);
	}

	public static boolean takeExtraStep(ServerLevel level, Entity vehicle, float rate) {
		return !vehicle.isRemoved() && vehicle.level() == level && motionRate(vehicle) == rate
				&& LevelTickRateState.takeMotionStep(level, vehicle);
	}
}
