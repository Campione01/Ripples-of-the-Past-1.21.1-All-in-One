package rotp.addons.tusk.client.spin;

/** How fast a spinning victim turns on screen: 18 degrees a tick, easing up to 54 over 200 ticks (0.8.0). */
public final class SpinVisualTiming {
    public static final int ACCELERATION_TICKS = 200;

    private SpinVisualTiming() {}

    public static double speed(double age) {
        double p = Math.max(0.0, Math.min(1.0, age / ACCELERATION_TICKS));
        return 18.0 + 36.0 * p * p * (3.0 - 2.0 * p);
    }

    /** The integral of {@link #speed}: the total turn in degrees after {@code age} ticks. */
    public static double angle(double age) {
        double t = Math.max(0.0, age);
        if (t >= ACCELERATION_TICKS) {
            return 7200.0 + 54.0 * (t - ACCELERATION_TICKS);
        }
        double p = t / ACCELERATION_TICKS;
        return 18.0 * t + 7200.0 * (p * p * p - 0.5 * p * p * p * p);
    }
}
