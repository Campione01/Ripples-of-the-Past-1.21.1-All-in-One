package rotp.core.api.client.render;

/**
 * Per-frame motion an add-on adds to the vanilla sky: faster clouds and star trails. Both default to no motion, and
 * both are skipped where the vanilla path is not the one drawing (a replaced sky, suppressed clouds, a shader pack's
 * own stars).
 */
public interface ClientSkyMotion {
	/**
	 * Game ticks added to the time the vanilla clouds scroll by. 0 leaves them as they are; a value that grows by
	 * more than one tick per tick makes them race. The add-on keeps its own running total, so a change of speed does
	 * not make the clouds jump: the clouds are drawn where this total puts them.
	 */
	default double cloudTimeOffsetTicks(float partialTick) {
		return 0.0D;
	}

	/**
	 * The length of the stars' trail, in degrees along the sky's rotation. 0 draws the stars as they are. A positive
	 * value draws each star with a fading arc behind it, in the direction the sky turns as time goes forward; a
	 * negative one draws it ahead. The value is limited to {@link ClientSkyMotions#MAX_TRAIL_DEGREES}.
	 */
	default float starTrailDegrees(float partialTick) {
		return 0.0F;
	}
}
