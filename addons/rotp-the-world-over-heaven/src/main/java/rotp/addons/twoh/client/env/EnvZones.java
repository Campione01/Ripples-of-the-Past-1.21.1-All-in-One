package rotp.addons.twoh.client.env;

import java.util.List;

/**
 * Which rule applies where (ADDENDUM-52 section 3; the gate's prototype env_zone.py), pure: for the camera, per kind
 * the most specific scope containing it, the newest among equals, with half a block of hysteresis at a wall (no flapping
 * while walking along it); for a precipitation column, the weather rule containing its centre (a column is a place: no
 * hysteresis); the time slid the shorter way round the day.
 */
public final class EnvZones {
    /** The soft switch: one second. */
    public static final float FADE_SECONDS = 1.0F;
    /** Blocks past a wall before the camera counts as across it. */
    public static final double HYSTERESIS = 0.5;
    /** Vanilla's precipitation radius with fancy graphics. */
    public static final int NEAR_COLUMNS = 10;
    /** A weather rule's columns are drawn out to here (a disc), faded, so a zone is seen from outside. */
    public static final int FAR_COLUMNS = 32;
    /** And the world's own columns this close outside a weather rule's wall. */
    public static final int WALL_BAND = 4;
    /** The four times of the time rule (the coordinator's ruling, 2026-11-27). */
    public static final long SUNRISE = 23500L;
    public static final long NOON = 6000L;
    public static final long SUNSET = 12500L;
    public static final long MIDNIGHT = 18000L;

    private EnvZones() {}

    /** a goes before b: the more specific scope, then the newer rule. */
    static boolean before(EnvZone a, EnvZone b) {
        int s = Integer.compare(a.scope().ordinal(), b.scope().ordinal());
        return s != 0 ? s < 0 : a.order() > b.order();
    }

    /**
     * The rule of this kind the point is in, or null. {@code current}: the one chosen last (its id), kept until the point
     * is HYSTERESIS past its wall; the others count only HYSTERESIS inside theirs.
     */
    public static EnvZone pick(List<EnvZone> zones, EnvZone.Kind kind, double x, double z, EnvZone current) {
        EnvZone best = null;
        for (EnvZone zn : zones) {
            if (zn.kind() != kind) {
                continue;
            }
            double need = current != null && zn.id() == current.id() ? -HYSTERESIS : HYSTERESIS;
            if (zn.depthIn(x, z) > need && (best == null || before(zn, best))) {
                best = zn;
            }
        }
        return best;
    }

    /** The weather rule over the column at block (x, z), or null: the world's own weather there. */
    public static EnvZone column(List<EnvZone> zones, int x, int z) {
        EnvZone best = null;
        for (EnvZone zn : zones) {
            if (zn.kind() == EnvZone.Kind.WEATHER && zn.depthIn(x + 0.5, z + 0.5) > 0.0 && (best == null || before(zn, best))) {
                best = zn;
            }
        }
        return best;
    }

    /** The column is the world's own, within WALL_BAND outside a weather rule's wall (drawn far as the border's other side). */
    public static boolean nearWall(List<EnvZone> zones, int x, int z) {
        for (EnvZone zn : zones) {
            if (zn.kind() == EnvZone.Kind.WEATHER && zn.walled()) {
                double d = zn.depthIn(x + 0.5, z + 0.5);
                if (d > -WALL_BAND && d <= 0.0) {
                    return true;
                }
            }
        }
        return false;
    }

    public static float smooth(float k) {
        float x = k < 0.0F ? 0.0F : Math.min(k, 1.0F);
        return x * x * (3.0F - 2.0F * x);
    }

    /** A day time from a toward b along the shorter way round the day (a tie goes forward), k eased 0..1; in [0, 24000). */
    public static double slide(double a, double b, float k) {
        double d = mod(b - a, 24000.0);
        if (d > 12000.0) {
            d -= 24000.0;
        }
        return mod(a + d * k, 24000.0);
    }

    static double mod(double v, double m) {
        double r = v % m;
        return r < 0.0 ? r + m : r;
    }
}
