package rotp.addons.madeinheaven.client.sky;

/**
 * Vanilla 1.21.1's overworld sky over one day as plain arithmetic (DimensionType.timeOfDay; the daylight curves of
 * ClientLevel.getSkyColor, getCloudColor, getSkyDarken and getStarBrightness and of FogRenderer.setupColor;
 * DimensionSpecialEffects.getSunriseColor), with each curve's mean over any span of day time (PFB-17): a frame's span
 * while the day turns slowly enough to follow, the whole day's once it turns faster. Day times are fractional day
 * ticks; a curve's mean is over time, not over the sun's angle, since vanilla's sun runs slower at noon.
 */
public final class SkyCycle {
    public static final double DAY_TICKS = 24000.0D;
    /** The sky's and the clouds' daylight, cos x 2 + 0.5 clamped; the fog's brightness is the same. */
    public static final int DAYLIGHT = 0;
    /** The world's light before the weather: getSkyDarken's cos x 2 + 0.2 clamped. */
    public static final int LIGHT = 1;
    public static final int STARS = 2;
    /**
     * The sunrise colour while the sun is in the west half of its turn (sin of its angle above 0, where vanilla turns its
     * fan and the fog's tint west): its alpha, then alpha x red, alpha x green and alpha x daylight. Its blue is 0.2.
     */
    public static final int WEST_ALPHA = 3;
    public static final int WEST_RED = 4;
    public static final int WEST_GREEN = 5;
    public static final int WEST_DAYLIGHT = 6;
    /** The same in the east half. */
    public static final int EAST_ALPHA = 7;
    public static final int EAST_RED = 8;
    public static final int EAST_GREEN = 9;
    public static final int EAST_DAYLIGHT = 10;
    public static final int CURVES = 11;
    public static final float SUNRISE_BLUE = 0.2F;
    static final int STEPS = 2048;
    private static final int SUBSTEPS = 8;
    private static final double STEP = DAY_TICKS / STEPS;
    // Shorter spans are read from the curve itself; a table step would smooth them.
    private static final double DIRECT_SPAN = 4.0D * STEP;
    private static final int DIRECT_SAMPLES = 8;
    /** A colour's number to this power is its light. */
    private static final double DISPLAY_GAMMA = 2.2D;
    private static final double[][] RUNNING = running();
    private static final double[] SEEN_MEAN_FOG = seenMeanFogs();

    private SkyCycle() {}

    /** DimensionType.timeOfDay for a fractional day time: 0 at noon (6000), 0.5 at midnight (18000). */
    public static double timeOfDay(double dayTime) {
        double shifted = dayTime / DAY_TICKS - 0.25D;
        double phase = shifted - Math.floor(shifted);
        return (phase * 2.0D + 0.5D - Math.cos(phase * Math.PI) * 0.5D) / 3.0D;
    }

    /** The sky's turns since day time 0, without wrapping: whole turns plus the time of day. */
    public static double turns(double dayTime) {
        return Math.floor(dayTime / DAY_TICKS - 0.25D) + timeOfDay(dayTime);
    }

    /** The day ticks since noon at a time of day: timeOfDay the other way round. */
    public static double sinceNoon(double timeOfDay) {
        double wanted = timeOfDay - Math.floor(timeOfDay);
        double phase = wanted;
        for (int i = 0; i < 5; i++) {
            double off = (phase * 2.0D + 0.5D - Math.cos(phase * Math.PI) * 0.5D) / 3.0D - wanted;
            phase = clamp(phase - off * 3.0D / (2.0D + 0.5D * Math.PI * Math.sin(phase * Math.PI)));
        }
        return phase * DAY_TICKS;
    }

    /** A curve's value at a day time. */
    public static double value(int curve, double dayTime) {
        return curve(curve, timeOfDay(dayTime));
    }

    /** A curve's mean over a whole day. */
    public static double mean(int curve) {
        return RUNNING[curve][STEPS] / DAY_TICKS;
    }

    /** A curve's mean over the day time from {@code from} to {@code to}; at a single moment, its value there. */
    public static double average(int curve, double from, double to) {
        double span = to - from;
        if (!(span > 0.0D)) {
            return value(curve, to);
        }
        if (span < DIRECT_SPAN) {
            double sum = 0.0D;
            for (int i = 0; i < DIRECT_SAMPLES; i++) {
                sum += value(curve, from + span * (i + 0.5D) / DIRECT_SAMPLES);
            }
            return sum / DIRECT_SAMPLES;
        }
        double[] running = RUNNING[curve];
        double fromDays = Math.floor(from / DAY_TICKS);
        double toDays = Math.floor(to / DAY_TICKS);
        double sum = (toDays - fromDays) * running[STEPS]
                + within(running, to - toDays * DAY_TICKS) - within(running, from - fromDays * DAY_TICKS);
        return sum / span;
    }

    /**
     * What the eye takes for a curve over a frame that ends at {@code to} and spans {@code span} day ticks: the frame's
     * own mean, eased into the whole day's mean by {@code averaging} (0 to 1) as the day turns too fast to follow.
     */
    public static double shown(int curve, double to, double span, float averaging) {
        double frame = average(curve, to - Math.max(0.0D, span), to);
        return frame + (mean(curve) - frame) * clamp(averaging);
    }

    /**
     * A time of day whose daylight is {@code daylight}: the sun on its way down in the west, between 75.5 degrees from
     * the zenith (daylight 1) and 104.5 (daylight 0). For a sky colour and clouds that read a time of day only through
     * their daylight.
     */
    public static float daylightTimeOfDay(double daylight) {
        double cos = (clamp(daylight) - 0.5D) / 2.0D;
        return (float) (Math.acos(cos) / (Math.PI * 2.0D));
    }

    /**
     * One channel (0 red, 1 green, 2 blue) of FogRenderer.setupColor's overworld colour before the far sky and the
     * weather go in, from the curves' values or their means, as it is linear in them: the biomes' fog colour
     * {@code biome} under the daylight's brightness, turned towards the sunrise colour on the side the camera looks to
     * ({@code lookX}, the look vector's x: west is -x) when the view is long enough for the tint ({@code tint}).
     */
    public static double fog(int channel, double biome, float[] curves, float lookX, boolean tint) {
        double scale = channel == 2 ? 0.91D : 0.94D;
        double floor = 1.0D - scale;
        double fog = biome * (scale * curves[DAYLIGHT] + floor);
        if (!tint) {
            return fog;
        }
        return fog + Math.max(0.0F, -lookX) * sunrise(channel, biome, curves, WEST_ALPHA, scale, floor)
                + Math.max(0.0F, lookX) * sunrise(channel, biome, curves, EAST_ALPHA, scale, floor);
    }

    /**
     * How much brighter the day's mean of one channel of the fog looks to an eye than the mean of the colours: an eye adds up light, and
     * a colour of half the number has far less than half the light. The bright days carry more of it than the dark nights take away.
     */
    public static double seenMeanFog(int channel) {
        return SEEN_MEAN_FOG[channel];
    }

    private static double[] seenMeanFogs() {
        double[] seen = new double[3];
        int samples = 2400;
        for (int channel = 0; channel < 3; channel++) {
            double scale = channel == 2 ? 0.91D : 0.94D;
            double light = 0.0D;
            for (int i = 0; i < samples; i++) {
                light += Math.pow(scale * value(DAYLIGHT, DAY_TICKS * (i + 0.5D) / samples) + 1.0D - scale, DISPLAY_GAMMA);
            }
            seen[channel] = Math.pow(light / samples, 1.0D / DISPLAY_GAMMA) / (scale * mean(DAYLIGHT) + 1.0D - scale);
        }
        return seen;
    }

    // fog x (1 - alpha) + sunrise x alpha, less the fog: one side's sunrise tint at full look
    private static double sunrise(int channel, double biome, float[] curves, int alpha, double scale, double floor) {
        double colour = channel == 0 ? curves[alpha + 1] : channel == 1 ? curves[alpha + 2] : SUNRISE_BLUE * curves[alpha];
        return colour - biome * (scale * curves[alpha + 3] + floor * curves[alpha]);
    }

    static double curve(int curve, double timeOfDay) {
        double angle = timeOfDay * Math.PI * 2.0D;
        double cos = Math.cos(angle);
        switch (curve) {
            case DAYLIGHT:
                return clamp(cos * 2.0D + 0.5D);
            case LIGHT:
                return clamp(cos * 2.0D + 0.2D);
            case STARS: {
                double dark = clamp(1.0D - (cos * 2.0D + 0.25D));
                return dark * dark * 0.5D;
            }
            default:
                break;
        }
        boolean west = Math.sin(angle) > 0.0D;
        if (west != (curve < EAST_ALPHA) || cos < -0.4D || cos > 0.4D) {
            return 0.0D;
        }
        double rise = cos / 0.4D * 0.5D + 0.5D;
        double alpha = 1.0D - (1.0D - Math.sin(rise * Math.PI)) * 0.99D;
        alpha *= alpha;
        switch (curve - (west ? WEST_ALPHA : EAST_ALPHA)) {
            case 0:
                return alpha;
            case 1:
                return alpha * (rise * 0.3D + 0.7D);
            case 2:
                return alpha * (rise * rise * 0.7D + 0.2D);
            default:
                return alpha * clamp(cos * 2.0D + 0.5D);
        }
    }

    // A day's running total of a curve, read between the table's steps.
    private static double within(double[] running, double dayTime) {
        double position = Math.max(0.0D, Math.min(STEPS, dayTime / STEP));
        int index = Math.min(STEPS - 1, (int) position);
        double fraction = position - index;
        return running[index] + (running[index + 1] - running[index]) * fraction;
    }

    private static double[][] running() {
        double[][] running = new double[CURVES][STEPS + 1];
        for (int curve = 0; curve < CURVES; curve++) {
            double total = 0.0D;
            for (int step = 0; step < STEPS; step++) {
                double sum = 0.0D;
                for (int sub = 0; sub < SUBSTEPS; sub++) {
                    sum += value(curve, (step + (sub + 0.5D) / SUBSTEPS) * STEP);
                }
                total += sum * STEP / SUBSTEPS;
                running[curve][step + 1] = total;
            }
        }
        return running;
    }

    static double clamp(double value) {
        return value < 0.0D ? 0.0D : Math.min(value, 1.0D);
    }

    static float clamp(float value) {
        return value < 0.0F ? 0.0F : Math.min(value, 1.0F);
    }
}
