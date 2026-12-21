package rotp.core.client.shader;

/**
 * For measuring only. The cheaper translucent Stand drawing (render types handed out again in later frames, each queued
 * group kept to its screen box, crowds of small things in shared passes) is always on. A client started with the Stand
 * drain profile on (-Drotp.standDrainProfile=true) can switch back to the earlier drawing with a client command
 * (StandSurfaceComparisonCommand) to compare both in one frozen scene. Without the profile nothing switches it and
 * nothing reads the switch.
 */
public final class StandSurfaceComparison {
	private static boolean earlierDrawing;

	private StandSurfaceComparison() {}

	public static boolean earlierDrawing() {
		return StandDrainProfile.ENABLED && earlierDrawing;
	}

	/** @return whether the switch took, which it does only with the Stand drain profile on */
	public static boolean setEarlierDrawing(boolean earlier) {
		if (!StandDrainProfile.ENABLED) {
			return false;
		}
		earlierDrawing = earlier;
		return true;
	}
}
