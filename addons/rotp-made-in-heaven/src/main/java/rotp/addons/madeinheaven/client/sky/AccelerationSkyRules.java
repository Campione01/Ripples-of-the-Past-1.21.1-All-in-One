package rotp.addons.madeinheaven.client.sky;

/**
 * The sky of an accelerating universe (DESIGN B.1 S0, RESEARCH 2.2, 2.3, 3.1 item 1), as pure curves of the
 * acceleration's phase and of how fast the day time runs: from phase 20 of a climb, and again in the catch-up, day and
 * night stop taking turns and merge into one pale sky, the stars shine through it ever brighter and leave trails, the
 * clouds race, the sun draws a band of light along its path that grows into a ring as time runs faster, and in the last
 * phases the sky darkens. As the
 * catch-up comes down through its phases near the original moment, it all eases back to the plain sky.
 */
public final class AccelerationSkyRules {
    /** The phase where the sky begins to change, and the one where the change is whole. */
    public static final int FIRST_PHASE = 20;
    public static final int FULL_PHASE = 31;
    /** The sky darkens over the last phases. */
    public static final int DARKENING_PHASE = 27;
    /** The merged sky of day and night, before it darkens. */
    public static final float RED = 0.42F;
    public static final float GREEN = 0.47F;
    public static final float BLUE = 0.66F;
    /** How much of the merged colour the sky takes at full strength. */
    public static final float COLOUR_SHARE = 0.85F;
    /** How dark the sky goes at the end, as a share of its colour taken away. */
    public static final float DARKEST = 0.6F;
    /** The world's light settles between day's and night's instead of flickering. */
    public static final float STEADY_LIGHT = 0.62F;
    public static final float LIGHT_SHARE = 0.9F;
    /** The lowest light vanilla gives, which the sky never goes under. */
    public static final float LEAST_LIGHT = 0.2F;
    /** Vanilla's brightest stars, at night. */
    public static final float BRIGHTEST_STARS = 0.5F;
    /** How long the eye keeps the sun's path, in ticks: the band is the arc the sun ran in that time. */
    public static final float TRAIL_TICKS = 12.0F;
    public static final float DAY_TICKS = 24000.0F;
    /** How many times faster than vanilla's the clouds race at full strength. */
    public static final float CLOUD_SPEED = 40.0F;
    /** A gap longer than this between two frames (a pause, a lag spike) is not counted as the clouds' running. */
    public static final double MOST_CLOUD_STEP_TICKS = 20.0D;
    /**
     * The stars' trails are at most this long: the core draws one copy of the stars per half degree up to 24, so a
     * longer trail would break into dots.
     */
    public static final float LONGEST_STAR_TRAIL = 12.0F;
    /**
     * The merged climb's ring (ADDENDUM-62 B.3): from RING_FROM of the climb's progress the sun and the moon draw light
     * along their path, the arc the eye keeps growing from TRAIL_TICKS to RING_TRAIL_TICKS of their run, so that the arcs
     * close into one ring of light; from RING_WHOLE_FROM the ring evens out until it is whole by RING_WHOLE.
     */
    public static final float RING_FROM = 0.6F;
    public static final float RING_FULL = 0.97F;
    public static final float RING_TRAIL_FROM = 0.62F;
    public static final float RING_TRAIL_SPAN = 0.36F;
    public static final float RING_TRAIL_TICKS = 120.0F;
    public static final float RING_WHOLE_FROM = 0.86F;
    public static final float RING_WHOLE = 0.96F;

    private AccelerationSkyRules() {}

    /** How bright the climb's ring is, 0 to 1, from the climb's progress. */
    public static float ringStrength(float progress) {
        return smooth((progress - RING_FROM) / (RING_FULL - RING_FROM));
    }

    /** How many ticks of the sun's run the eye keeps as the ring, from the climb's progress. */
    public static float ringTrailTicks(float progress) {
        float grown = smooth((progress - RING_TRAIL_FROM) / RING_TRAIL_SPAN);
        return TRAIL_TICKS + (RING_TRAIL_TICKS - TRAIL_TICKS) * grown * grown;
    }

    /** The degrees of their path the sun's and the moon's arcs cover, from the sky's rate and the climb's progress. */
    public static float ringDegrees(float skyRate, float progress) {
        if (!(skyRate > 0.0F)) {
            return 0.0F;
        }
        return Math.min(360.0F, skyRate * 360.0F / DAY_TICKS * ringTrailTicks(progress));
    }

    /** How even the ring is, 0 (bright at the sun, fading to its tail) to 1 (one whole ring). */
    public static float ringWhole(float progress) {
        return smooth((progress - RING_WHOLE_FROM) / (RING_WHOLE - RING_WHOLE_FROM));
    }

    /** How much of the accelerated sky shows, 0 to 1. */
    public static float strength(boolean accelerating, int phase) {
        if (!accelerating) {
            return 0.0F;
        }
        return smooth((phase - FIRST_PHASE) / (float) (FULL_PHASE - FIRST_PHASE));
    }

    /** How far the sky has darkened towards the end, 0 to 1. */
    public static float darkening(boolean accelerating, int phase) {
        if (!accelerating) {
            return 0.0F;
        }
        return smooth((phase - DARKENING_PHASE) / (float) (FULL_PHASE - DARKENING_PHASE));
    }

    /** One channel of the sky's colour: towards the merged sky, then darker. */
    public static float skyChannel(float original, float merged, float strength, float darkening) {
        float mixed = original + (merged - original) * COLOUR_SHARE * strength;
        return mixed * (1.0F - DARKEST * darkening);
    }

    /** The world's light, which vanilla takes from the sky: steady, then lower as the sky darkens. */
    public static float skyDarken(float original, float strength, float darkening) {
        float steady = original + (STEADY_LIGHT - original) * LIGHT_SHARE * strength;
        float darker = steady * (1.0F - 0.35F * darkening);
        return Math.max(LEAST_LIGHT, Math.min(1.0F, darker));
    }

    /** The stars: never dimmer than vanilla's, shining by day as the acceleration grows, brightest at the end. */
    public static float starBrightness(float original, float strength, float darkening) {
        float accelerated = BRIGHTEST_STARS * strength * (0.6F + 0.4F * darkening);
        return Math.max(original, Math.min(BRIGHTEST_STARS, accelerated));
    }

    /** The degrees of its path the sun's band covers, from the day time the sky runs per tick; a whole ring at most. */
    public static float bandDegrees(float dayTicksPerTick) {
        if (!(dayTicksPerTick > 0.0F)) {
            return 0.0F;
        }
        return Math.min(360.0F, dayTicksPerTick * 360.0F / DAY_TICKS * TRAIL_TICKS);
    }

    /** How bright the band is at a share of its length behind the sun, 0 at the sun to 1 at its tail. */
    public static float bandAlpha(float behind, float strength) {
        float tail = 1.0F - Math.max(0.0F, Math.min(1.0F, behind));
        return strength * tail * tail;
    }

    /** How many times vanilla's speed the clouds race at. */
    public static float cloudSpeed(float strength) {
        return 1.0F + (CLOUD_SPEED - 1.0F) * Math.max(0.0F, Math.min(1.0F, strength));
    }

    /**
     * The clouds' running total of extra ticks after {@code elapsedTicks} at {@code speed}: the total only ever grows by
     * what the clouds ran faster than vanilla, so a change of speed moves them on from where they are.
     */
    public static double cloudTicks(double total, float speed, double elapsedTicks) {
        if (!(elapsedTicks > 0.0D) || elapsedTicks > MOST_CLOUD_STEP_TICKS) {
            return total;
        }
        return total + (speed - 1.0D) * elapsedTicks;
    }

    /** The stars' trail: the arc the sky turned in the eye's {@link #TRAIL_TICKS}, short enough to stay whole. */
    public static float starTrailDegrees(float dayTicksPerTick, float strength) {
        return Math.max(0.0F, Math.min(1.0F, strength)) * Math.min(LONGEST_STAR_TRAIL, bandDegrees(dayTicksPerTick));
    }

    /**
     * The day time the sky ran per tick, smoothed: a climb steps every other tick, and a time command or a cut jumps,
     * which is no running at all.
     */
    public static float smoothSpeed(float previous, long step) {
        if (step < 0L || step > DAY_TICKS) {
            return previous * 0.8F;
        }
        return previous * 0.8F + step * 0.2F;
    }

    static float smooth(float value) {
        float clamped = value <= 0.0F ? 0.0F : Math.min(value, 1.0F);
        return clamped * clamped * (3.0F - 2.0F * clamped);
    }
}
