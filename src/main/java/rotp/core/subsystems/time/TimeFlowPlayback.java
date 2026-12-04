package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

/**
 * How a client plays back the poses the server sends of a boat or minecart that a time-flow field moves. The server
 * moves it floor((t + 1) r) - floor(t r) steps at game time t, so above rate 1 a pose arrives every tick and below it
 * one arrives every 1/r ticks, rounded down or up. Each pose is approached in equal parts over the ticks until the
 * next one is due and one or two more, which keeps the motion even when a pose comes a tick late. Plain arithmetic:
 * it loads no game class.
 */
@ApiStatus.Internal
public final class TimeFlowPlayback {
	/** A vehicle moved further than this between two server ticks by something other than its own motion was moved there. */
	public static final double RELOCATION_DISTANCE = 8.0;
	// EntityTimeRates.MAX_RATE and TimeFlowFields.MIN_RATE, repeated here so that this class stays free of game classes
	private static final float MAX_RATE = 64.0F;
	private static final float MIN_RATE = 1.0F / 40.0F;

	private TimeFlowPlayback() {}

	/**
	 * What the server hands the driver of a boat when a field stops moving it: the last pose it computed and the
	 * velocities its next step would have started from, a step being one vanilla tick.
	 */
	public record Handoff(double x, double y, double z, float yRot, double vx, double vy, double vz, float turnVelocity) {
		public boolean isValid() {
			return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Float.isFinite(yRot)
					&& Double.isFinite(vx) && Double.isFinite(vy) && Double.isFinite(vz) && Float.isFinite(turnVelocity);
		}
	}

	/** Whether a rate from the wire is one a field can have. */
	public static boolean isFieldRate(float rate) {
		return rate >= MIN_RATE && rate <= MAX_RATE;
	}

	/** The most ticks between two poses of a moving vehicle at this rate: 1 from rate 1 up. */
	public static int poseInterval(float rate) {
		if (!(rate < 1.0F) || !(rate > 0.0F)) {
			return 1;
		}
		// 1 / 0.2F is a hair under 5: the slack keeps it from rounding up to 6.
		return (int) Math.ceil(1.0 / rate - 1.0E-4);
	}

	/**
	 * The ticks a new pose is approached over. The driver's own boat follows one tick behind the pose stream, so that
	 * it is close to the server's when the field hands it back; everyone else's follows two behind, as vanilla does
	 * for a living entity.
	 */
	public static int lerpSteps(float rate, boolean driven) {
		return poseInterval(rate) + (driven ? 1 : 2);
	}

	/**
	 * The ticks over which the driver's boat glides one step of its own motion on when a field below rate 1 takes it
	 * over. Its first pose is up to a pose interval away, and the boat would stand still until then; at this pace
	 * it is still short of that pose when it comes.
	 */
	public static int entrySteps(float rate) {
		return 2 * poseInterval(rate) + 1;
	}

	/** The most ticks after a field below rate 1 takes a driven boat over that its driver's poses still count. */
	public static final int DRIVER_POSE_TICKS = 5;

	/**
	 * Whether the server takes a driver's pose of a boat that a field below rate 1 took over {@code ticks} ticks ago
	 * (the takeover's own tick counts as 1): until the field has stepped it. The driver's client rowed on at its own
	 * speed until it heard of the field; its poses of those ticks are still on their way, and dropped they would leave
	 * the client ahead of the slow pose stream, to stop and slip back until the server caught up.
	 */
	public static boolean takesDriverPose(int ticks, boolean stepped) {
		return !stepped && ticks >= 1 && ticks <= DRIVER_POSE_TICKS;
	}

	/**
	 * The ticks the driver's boat takes to cover what its playback had left when the field hands it back: it reaches
	 * the pose the server stopped at in even parts and moves itself from there, instead of leaping to it in one tick.
	 */
	public static int handBackSteps(int remaining) {
		return Math.max(0, Math.min(remaining, 3));
	}

	/** Whether the server should tell clients to place the vehicle instead of gliding it there. */
	public static boolean isRelocation(double dx, double dy, double dz) {
		return dx * dx + dy * dy + dz * dz > RELOCATION_DISTANCE * RELOCATION_DISTANCE;
	}

	/** The shortest turn from one yaw to another, in degrees within [-180, 180). */
	public static float turn(float fromYaw, float toYaw) {
		float turn = (toYaw - fromYaw) % 360.0F;
		if (turn >= 180.0F) {
			turn -= 360.0F;
		}
		if (turn < -180.0F) {
			turn += 360.0F;
		}
		return turn;
	}
}
