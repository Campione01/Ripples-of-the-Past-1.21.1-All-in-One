package rotp.core.client.timeflow;

/** Implemented by Boat and AbstractMinecart on a client: their own packet interpolation, aimed by the pose stream. */
public interface TimeFlowLerpTarget {
	/** Approaches the pose in equal parts over this many of the vehicle's ticks. */
	void jojo_ripples$lerpToward(double x, double y, double z, float yRot, float xRot, int steps);

	/** Drops what is left of the approach: the vehicle stays where it is. */
	void jojo_ripples$stopLerp();
}
