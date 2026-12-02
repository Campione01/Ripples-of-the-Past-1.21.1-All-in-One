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

	public static float motionRate(Entity vehicle) {
		if (!(vehicle.level() instanceof ServerLevel level) || vehicle.isPassenger()
				|| !TimeFlowFields.hasFields(level.getServer())) {
			return EntityTimeRates.NO_RATE;
		}
		float rate = EntityTimeRates.fieldRate(EntityTimeRates.Channel.ENTITY_TICK, vehicle);
		return Float.isNaN(rate) || rate == 1.0F || TimeStopState.shouldFreezeOnServer(vehicle)
				? EntityTimeRates.NO_RATE : rate;
	}

	public static int steps(ServerLevel level, float rate) {
		return Float.isNaN(rate) ? 1 : LevelTickRateState.stepsAt(level.getGameTime(), rate, 1);
	}

	public static boolean takeExtraStep(ServerLevel level, Entity vehicle, float rate) {
		return !vehicle.isRemoved() && vehicle.level() == level && motionRate(vehicle) == rate
				&& LevelTickRateState.takeExtraEntityTick(level);
	}
}
