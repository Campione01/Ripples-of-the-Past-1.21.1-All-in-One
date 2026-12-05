package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** The first tracking sample after a locally simulated entity slows down. */
@ApiStatus.Internal
public final class TimeFlowSlowEntry {
	// The forced tracker update is a server tick after the rate. Allow for client tick skew and packet delivery.
	private static final int WAIT = 4;
	// Relative positions are quantized to 1/4096 of a block.
	private static final double POSITION_TOLERANCE_SQR = 1.0 / (2048.0 * 2048.0);

	private final TimeFlowEntityClock clock;
	private final long started;
	private final Vec3 previous;
	private final Vec3 predicted;
	private final Vec3 movement;
	private boolean kept;
	private boolean closed;

	public TimeFlowSlowEntry(Entity entity, TimeFlowEntityClock clock, long tick) {
		this.clock = clock;
		started = tick;
		previous = new Vec3(entity.xOld, entity.yOld, entity.zOld);
		predicted = entity.position();
		movement = predicted.subtract(previous);
		clock.holdUntilPlaced(Math.min(WAIT, (int) (1.0F / clock.rate())));
	}

	/**
	 * The tracker still has the start of a step that the client has already taken. Keep that step once.
	 * The packet decoder still advances its position base and retains its rotation and motion updates.
	 */
	public boolean keepPrediction(Entity entity, double x, double y, double z, boolean onGround, long tick) {
		if (closed) {
			return false;
		}
		if (tick - started <= WAIT && !entity.isPassenger() && !entity.isVehicle() && onGround == entity.onGround()
				&& predicted.equals(entity.position()) && movement.lengthSqr() > POSITION_TOLERANCE_SQR
				&& movement.dot(entity.getDeltaMovement()) > 0.0 && previous.distanceToSqr(x, y, z) <= POSITION_TOLERANCE_SQR) {
			if (!kept) {
				clock.keepPredictedStep();
				kept = true;
			}
			return true;
		}
		closed = true;
		if (kept && predicted.distanceToSqr(x, y, z) > POSITION_TOLERANCE_SQR) {
			clock.forgetPredictedStep();
		}
		return false;
	}

	/** Absolute placement supersedes the prediction, including between the rate and the first relative update. */
	public void relocated() {
		closed = true;
		clock.forgetPredictedStep();
	}
}
