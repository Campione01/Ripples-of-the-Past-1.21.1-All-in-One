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
	private static final double POSITION_TOLERANCE = 1.0 / 2048.0;
	private static final double POSITION_TOLERANCE_SQR = POSITION_TOLERANCE * POSITION_TOLERANCE;
	// The tracker sends an entity's motion cut off to 1/8000 of a block a tick, so a client that simulates it is a little
	// off the server's entity by the time of a sample: a few millimetres over the ticks since the last one.
	private static final double MAX_DRIFT = 1.0 / 32.0;
	// Of the step the client took, how far from its start a sample may be and still be that start.
	private static final double STEP_FRACTION = 0.25;

	private final TimeFlowEntityClock clock;
	private final long started;
	private final Vec3 previous;
	private final Vec3 predicted;
	private final Vec3 movement;
	private final double reachSqr;
	private boolean kept;
	private boolean keptNow;
	private boolean closed;

	public TimeFlowSlowEntry(Entity entity, TimeFlowEntityClock clock, long tick) {
		this.clock = clock;
		started = tick;
		previous = new Vec3(entity.xOld, entity.yOld, entity.zOld);
		predicted = entity.position();
		movement = predicted.subtract(previous);
		double reach = Math.max(POSITION_TOLERANCE, Math.min(MAX_DRIFT, Math.sqrt(movement.lengthSqr()) * STEP_FRACTION));
		reachSqr = reach * reach;
		clock.holdUntilPlaced(Math.min(WAIT, (int) (1.0F / clock.rate())));
	}

	/**
	 * The tracker still has the start of a step that the client has already taken, in a relative or an absolute position.
	 * Keep that step once. The packet decoder still advances its position base and retains its rotation and motion updates.
	 */
	public boolean keepPrediction(Entity entity, double x, double y, double z, boolean onGround, long tick) {
		keptNow = false;
		if (closed) {
			return false;
		}
		if (tick - started <= WAIT && !entity.isPassenger() && !entity.isVehicle() && onGround == entity.onGround()
				&& predicted.equals(entity.position()) && movement.lengthSqr() > POSITION_TOLERANCE_SQR
				&& movement.dot(entity.getDeltaMovement()) > 0.0 && previous.distanceToSqr(x, y, z) <= reachSqr) {
			if (!kept) {
				clock.keepPredictedStep();
				kept = true;
			}
			keptNow = true;
			return true;
		}
		closed = true;
		if (kept && predicted.distanceToSqr(x, y, z) > reachSqr) {
			clock.forgetPredictedStep();
		}
		return false;
	}

	/** Absolute placement supersedes the prediction, unless it was just kept as the start of the step. */
	public void relocated() {
		if (keptNow) {
			keptNow = false;
			return;
		}
		closed = true;
		clock.forgetPredictedStep();
	}
}
