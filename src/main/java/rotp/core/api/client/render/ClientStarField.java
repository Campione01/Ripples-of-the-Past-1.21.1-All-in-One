package rotp.core.api.client.render;

import java.util.List;

/**
 * One night sky's stars, as a provider hands them to {@link ClientStarFields}.
 *
 * <p>The mesh is built from {@link #stars()} when {@link #key()} first appears or changes, not every frame, so
 * a provider returns the same field object while its sky does not change and a new key when it does (a
 * universe's sky seed, say).</p>
 */
public interface ClientStarField {
	/** Names this catalogue. A value other than the last one drawn rebuilds the star mesh. */
	long key();

	/** Every star, in drawing order. A star that breaks {@link Star}'s format is left out. */
	List<Star> stars();

	/**
	 * One star as a square that faces the viewer, laid out as vanilla's stars are: it is placed on the sphere of
	 * radius {@value ClientStarFields#SKY_RADIUS} that turns with the time of day.
	 *
	 * @param x direction from the viewer, any length but not zero; it is scaled to the sphere
	 * @param y see x
	 * @param z see x
	 * @param size half the square's side, in blocks on that sphere; vanilla draws 0.15 to 0.25
	 * @param roll the square's turn about its direction, in radians; vanilla draws 0 to 2 pi
	 * @param argb colour as 0xAARRGGBB. It is multiplied by the sky's star brightness, alpha included, so a dim star
	 *             has a low alpha or dark colour; vanilla's are 0xFFFFFFFF
	 */
	record Star(float x, float y, float z, float size, float roll, int argb) {
		/** Whether the star can be drawn: finite numbers, a direction with length, a size above zero. */
		public boolean isValid() {
			return Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z) && Float.isFinite(size) && Float.isFinite(roll)
					&& size > 0.0F && x * x + y * y + z * z > 1.0E-12F;
		}
	}
}
