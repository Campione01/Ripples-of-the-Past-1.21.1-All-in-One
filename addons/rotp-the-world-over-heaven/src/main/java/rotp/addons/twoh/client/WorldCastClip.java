package rotp.addons.twoh.client;

/**
 * Where in overwrite_cast (2.4 s) a Stand is: it rises into the pose, turns round in a loop for as long as he speaks and
 * lets the pose go once the world has changed. The rise and the loop are stretched to the length of the line, so that
 * the last round ends with it and the release follows without a jump. Pure.
 */
public final class WorldCastClip {
    static final float LOOP_FROM = 12.0F;
    static final float LOOP_TO = 32.0F;
    static final float END = 48.0F;
    private static final float ROUND = LOOP_TO - LOOP_FROM;
    /** Ticks past the line's end after which nobody will say any more how it went. */
    public static final float LATE_TICKS = 100.0F;

    private WorldCastClip() {}

    /** While he speaks, {@code age} ticks into a line of {@code ticks}; below 0 when the pose is over. */
    static float speaking(float age, int ticks) {
        if (ticks <= 0 || age > ticks + LATE_TICKS) {
            return -1.0F;
        }
        float length = LOOP_TO + ROUND * Math.max(0, Math.round((ticks - LOOP_TO) / ROUND));
        float at = Math.clamp(age, 0.0F, ticks) * length / ticks;
        return at < LOOP_TO ? at : LOOP_FROM + (at - LOOP_FROM) % ROUND;
    }

    /** {@code age} ticks after the world changed; below 0 when the pose is over. */
    static float written(float age) {
        float at = LOOP_TO + Math.max(0.0F, age);
        return at < END ? at : -1.0F;
    }
}
