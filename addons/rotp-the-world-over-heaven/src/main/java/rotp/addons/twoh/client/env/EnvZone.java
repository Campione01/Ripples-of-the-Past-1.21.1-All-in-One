package rotp.addons.twoh.client.env;

/**
 * One environment world rule as the client sees it (ADDENDUM-52 section 1): what it changes (weather, time or gravity),
 * where (a region's upright cylinder, from bedrock to the zenith, or a whole scope: the caster's realm, the dimension,
 * every dimension), and to what. {@code order}: a newer rule has a larger one (the newest wins among equals).
 * The world-rule lane's sync decides how these reach the client; until its fields are given, {@link EnvZones#source}
 * is a stub.
 */
public record EnvZone(long id, Kind kind, Scope scope, double cx, double cz, double radius, Weather weather, long dayTime,
                      boolean frozen, float gravity, long order) {
    public enum Kind { WEATHER, TIME, GRAVITY }

    /** Most specific first: a region beats the realm, the realm the dimension, the dimension every dimension. */
    public enum Scope { REGION, HEAVEN, DIMENSION, UNIVERSE }

    public enum Weather {
        CLEAR(0.0F, 0.0F, null), RAIN(1.0F, 0.0F, Precip.RAIN), THUNDER(1.0F, 1.0F, Precip.RAIN), SNOW(1.0F, 0.0F, Precip.SNOW);

        /** What the sky is told (rain level, thunder level): snow greys the sky as rain does. */
        public final float rain;
        public final float thunder;
        /** What its precipitation columns draw (none when clear). */
        public final Precip precip;

        Weather(float rain, float thunder, Precip precip) {
            this.rain = rain;
            this.thunder = thunder;
            this.precip = precip;
        }
    }

    public enum Precip { RAIN, SNOW }

    /** A region's rule (radius in blocks). */
    public static EnvZone region(long id, Kind kind, double cx, double cz, double radius, Weather weather, long dayTime,
                                 boolean frozen, float gravity, long order) {
        return new EnvZone(id, kind, Scope.REGION, cx, cz, radius, weather, dayTime, frozen, gravity, order);
    }

    /** A rule over a whole scope (no wall). */
    public static EnvZone whole(long id, Kind kind, Scope scope, Weather weather, long dayTime, boolean frozen, float gravity,
                                long order) {
        return new EnvZone(id, kind, scope, 0.0, 0.0, Double.NaN, weather, dayTime, frozen, gravity, order);
    }

    public boolean walled() {
        return !Double.isNaN(radius);
    }

    /** Blocks inside the wall (negative outside); +infinity for a rule without a wall. */
    public double depthIn(double x, double z) {
        if (!walled()) {
            return Double.POSITIVE_INFINITY;
        }
        return radius - Math.hypot(x - cx, z - cz);
    }

    public boolean contains(double x, double z) {
        return depthIn(x, z) > 0.0;
    }
}
