package rotp.core.client.shader;

/**
 * How the still of a frozen player (FrozenViewStill) covers a screen of another shape: scaled until both sides are covered
 * and the overhang cut off, never a bar and never a fresh view. No client types, so that a server game test can ask it.
 */
public final class FrozenViewCover {
	private FrozenViewCover() {}

	/** How much of the still one screen spans, per axis, from its middle: 1 for a whole side, less where it is cut. */
	public static float[] scale(int screenWidth, int screenHeight, int stillWidth, int stillHeight) {
		float screen = (float) Math.max(1, screenWidth) / Math.max(1, screenHeight);
		float taken = (float) Math.max(1, stillWidth) / Math.max(1, stillHeight);
		return new float[] { screen < taken ? screen / taken : 1.0F, screen > taken ? taken / screen : 1.0F };
	}
}
