package rotp.addons.softandwet.client.film;

/** Where the films see the sun: on the path a shader pack draws it, not only vanilla's. */
public final class FilmSky {
    private FilmSky() {}

    /**
     * The direction to the sun at {@code timeOfDay} (the level's 0-1 sky angle) on a path turned by {@code tiltDegrees}
     * (a shader pack's sunPathRotation, 0 for vanilla's), placed as Iris places the pack's sun: turned -90 degrees about
     * Y, then by the tilt about Z, then by the sky angle about X, applied to straight up.
     */
    public static float[] sunDirection(float timeOfDay, float tiltDegrees) {
        double angle = timeOfDay * 2.0 * Math.PI;
        double tilt = Math.toRadians(tiltDegrees);
        double up = Math.cos(angle);
        return new float[] {(float) -Math.sin(angle), (float) (Math.cos(tilt) * up), (float) (-Math.sin(tilt) * up)};
    }
}
