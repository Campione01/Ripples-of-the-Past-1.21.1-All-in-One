package rotp.addons.scarymonsters.attack;

/**
 * Where an attack-born dinosaur's particles go (A20), as plain numbers so they can be checked without a game: the sonic
 * line as vanilla's Warden draws it, the spit's trail from the mouth, and the block dust of the crumble, sized by the
 * body and falling from its top to its feet. The poofs at birth and at the end are vanilla's own entity events.
 */
public final class AttackBornEffects {
    /** Vanilla's SonicBoom: particles a block apart from the mouth to the target's eyes and on, until this many past the length. */
    public static final int SONIC_OVERSHOOT = 7;
    /** The spit's trail: a puff every half block from the mouth, each drifting on toward the target at this speed. */
    public static final double SPIT_STEP = 0.5D;
    public static final double SPIT_DRIFT = 0.15D;
    /** The armour stand's breaking particles: their speed, and a quarter of the body as their spread across. */
    public static final double DUST_SPEED = 0.05D;
    public static final int DUST_MIN = 2;
    public static final int DUST_MAX = 10;
    private static final double DUST_PER_AREA = 2.5D;

    private AttackBornEffects() {}

    /** The points of a sonic line, {@code floor(length) + SONIC_OVERSHOOT - 1} of them, the first one block out. */
    public static double[][] sonicLine(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        double dx = toX - fromX;
        double dy = toY - fromY;
        double dz = toZ - fromZ;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(length > 0)) return new double[0][];
        int end = (int) Math.floor(length) + SONIC_OVERSHOOT;
        double[][] points = new double[end - 1][];
        for (int step = 1; step < end; step++) {
            points[step - 1] = new double[] {fromX + dx / length * step, fromY + dy / length * step, fromZ + dz / length * step};
        }
        return points;
    }

    /** The spit's puffs: one at the mouth and one every {@link #SPIT_STEP} before the target, never past it. */
    public static double[][] spitTrail(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        double dx = toX - fromX;
        double dy = toY - fromY;
        double dz = toZ - fromZ;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(length > 0)) return new double[0][];
        int count = Math.max(1, (int) Math.ceil(length / SPIT_STEP));
        double[][] points = new double[count][];
        for (int step = 0; step < count; step++) {
            double along = step * SPIT_STEP;
            points[step] = new double[] {fromX + dx / length * along, fromY + dy / length * along, fromZ + dz / length * along};
        }
        return points;
    }

    /** The mouth: at the eyes, half the body's width ahead along its yaw (Minecraft's degrees: 0 faces +z, 90 faces -x). */
    public static double[] mouth(double x, double eyeY, double z, float yawDegrees, float width) {
        double yaw = Math.toRadians(yawDegrees);
        return new double[] {x - Math.sin(yaw) * width / 2.0D, eyeY, z + Math.cos(yaw) * width / 2.0D};
    }

    /** Block dust per tick of the crumble: more for a bigger body, from {@link #DUST_MIN} to {@link #DUST_MAX}. */
    public static int dustPerTick(float width, float height) {
        int count = (int) Math.round(DUST_PER_AREA * width * height);
        return Math.max(DUST_MIN, Math.min(DUST_MAX, count));
    }

    /** The height the dust falls from on tick {@code tick} of a crumble {@code ticks} long: a band from the top to the feet. */
    public static double dustY(double feetY, float height, long tick, int ticks) {
        double part = Math.max(0.0D, Math.min(1.0D, (tick + 0.5D) / ticks));
        return feetY + height * (1.0D - part);
    }

    /** How tall the falling band is spread: one tick's share of the body, halved for the spread either way. */
    public static double dustBand(float height, int ticks) {
        return (double) height / ticks / 2.0D;
    }
}
