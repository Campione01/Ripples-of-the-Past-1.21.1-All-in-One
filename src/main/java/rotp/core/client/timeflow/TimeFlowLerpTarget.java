package rotp.core.client.timeflow;

/** Implemented by Boat and AbstractMinecart on a client: their own packet interpolation, aimed by the pose stream. */
public interface TimeFlowLerpTarget {
	/** Approaches the pose in equal parts over this many of the vehicle's ticks. */
	void jojo_ripples$lerpToward(double x, double y, double z, float yRot, float xRot, int steps);

	/** Drops what is left of the approach: the vehicle stays where it is. */
	void jojo_ripples$stopLerp();

	/**
	 * Glides the boat its driver's client moved until now on toward where its next step takes it. The pose the server
	 * sends of the moment it took the boat over is behind that already: {@link #jojo_ripples$coversNextPose} says so.
	 */
	default void jojo_ripples$glideOn(double x, double y, double z, float yRot, float xRot, int steps) {
		jojo_ripples$lerpToward(x, y, z, yRot, xRot, steps);
	}

	/** Whether the pose that comes now is one a glide of {@link #jojo_ripples$glideOn} already covers: once. */
	default boolean jojo_ripples$coversNextPose() {
		return false;
	}
}
