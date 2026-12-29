package rotp.addons.madeinheaven.client.sky;

/**
 * The accelerating universe's sky as pure rules (PFB-17, MIH-REALISM "Client side"): the sky is vanilla's own, run at the
 * day time's real rate. The day time the sky shows runs on between the server's ticks at the synced rate; what an eye keeps
 * of the sun and the moon for a moment draws out behind them, so the faster they race the longer their light reaches back,
 * until it closes to a ring; past about two turns a second the sky's light, colour and stars settle on the day's mean instead of
 * flickering (photosensitivity), and the clocks spin at the real rate up to a readable speed. The clouds still race
 * from phase 20 and ease back as a catch-up comes down near the original moment.
 */
public final class AccelerationSkyRules {
    /** The phase where the clouds begin to race, and the one where they race fastest. */
    public static final int FIRST_PHASE = 20;
    public static final int FULL_PHASE = 31;
    public static final float DAY_TICKS = 24000.0F;
    /** How many times faster than vanilla's the clouds race at full strength. */
    public static final float CLOUD_SPEED = 40.0F;
    /** A gap longer than this between two frames (a pause, a lag spike) is not counted as the clouds' running. */
    public static final double MOST_CLOUD_STEP_TICKS = 20.0D;
    /**
     * With the core drawing vanilla's sky (another sky in place of this one's), the stars' trail is the arc the sky turns
     * in TRAIL_TICKS, at most LONGEST_STAR_TRAIL: the core draws one copy of the stars per half degree up to 24.
     */
    public static final float TRAIL_TICKS = 12.0F;
    public static final float LONGEST_STAR_TRAIL = 12.0F;
    /** From AVERAGE_FROM_HZ turns a second the sky eases towards the day's mean, which it shows whole from AVERAGE_FULL_HZ. */
    public static final float AVERAGE_FROM_HZ = 1.0F;
    public static final float AVERAGE_FULL_HZ = 2.0F;
    /** How quickly the eye's averaging follows a change of rate, in seconds. */
    public static final float AVERAGE_SECONDS = 0.3F;
    /** From this much averaging a shader pack's sun, of which there is one a frame, comes to rest; below the other it starts off again. */
    public static final float PARKED = 0.98F;
    public static final float UNPARKED = 0.5F;
    /** How quickly the shown day time takes up a difference from the server's, in ticks. */
    public static final double CATCH_TICKS = 4.0D;
    /** A difference larger than this (a time command, a cut, a long stall) is jumped, not run. */
    public static final double LEAST_SNAP_TICKS = 2400.0D;
    public static final double SNAP_STEPS = 3.0D;
    /** A frame longer than this many ticks (a hitch) counts as this many for the exposure. */
    public static final double LONGEST_FRAME_TICKS = 4.0D;
    public static final double FRAME_EASE = 0.25D;
    /** So long an eye keeps what it has seen: after it, a little more than a third is left of where a body was. */
    public static final double PERSISTENCE_SECONDS = 0.1D;
    /**
     * How far a body's light reaches back, in radians of its path: up to ROUND_FROM the body is vanilla's own picture and nothing
     * else, from ROUND_FULL on only the round trail its motion makes of it. The bright core of vanilla's sun is about 0.15 wide.
     */
    public static final float ROUND_FROM = 0.2F;
    public static final float ROUND_FULL = 0.9F;
    /**
     * From EVEN_FROM_HZ turns a second a frame and the next see the body in places that have nothing to do with one another, and its
     * trail would flicker: it goes over into the even ring, which it is from EVEN_FULL_HZ on.
     */
    public static final float EVEN_FROM_HZ = 3.0F;
    public static final float EVEN_FULL_HZ = 12.0F;
    /**
     * The height above the horizon a shader pack's sun rests at, in degrees: an afternoon, for its light lies between noon and night.
     * A pack that tilts the path much has no such height near noon; it rests at least so far from the top of its path.
     */
    public static final double REST_HEIGHT_DEGREES = 40.0D;
    public static final double REST_LEAST_FROM_TOP_DEGREES = 25.0D;
    /** The stars' trails, by how far they reach back in radians, and how bright an arc and a whole circle are against the star. */
    public static final float STAR_TRAIL_FROM = 0.05F;
    public static final float STAR_TRAIL_FULL = 0.4F;
    public static final float STAR_ARC_LIGHT = 1.8F;
    public static final float STAR_CIRCLE_LIGHT = 0.54F;
    /** What is left of the zenith's red, green and blue once the sky shows the day's mean: day and night together are deeper than day. */
    public static final float[] MEAN_ZENITH = {0.92F, 0.80F, 0.74F};
    /** The light of the stars' trail within one frame grows with its length to this power. */
    public static final float EXPOSURE = 0.6F;
    /** The stars: one copy per STAR_SPACING degrees of their turn, at most MOST_STAR_COPIES, gone from STAR_GONE. */
    public static final float STAR_SPACING = 0.25F;
    public static final int MOST_STAR_COPIES = 48;
    public static final float STAR_CORE = 0.12F;
    public static final float STAR_FADE_FROM = 12.0F;
    public static final float STAR_GONE = 30.0F;
    /** The fastest a clock's hand turns while the day runs, in turns a second: quick, but still a turning hand. */
    public static final double DIAL_TURNS_PER_SECOND = 1.5D;

    private AccelerationSkyRules() {}

    /** How fast the clouds race, 0 to 1, from the phase of a running acceleration. */
    public static float strength(boolean accelerating, int phase) {
        if (!accelerating) {
            return 0.0F;
        }
        return smooth((phase - FIRST_PHASE) / (float) (FULL_PHASE - FIRST_PHASE));
    }

    /** What is done with a level's own sky while its time races. */
    public enum SkyWay {
        /** The overworld's: this module's sky is drawn in its place, or its trail goes into a shader pack's picture of it. */
        IN_PLACE,
        /** Another ordinary sky, a mod's: it stays as it is, and the round trail is added over it. */
        RING_ADDED,
        /** No ordinary sky, or none is seen: nothing is drawn. */
        LEFT
    }

    /**
     * @param isOverworlds the level's effects are of the overworld's own class
     * @param isNormal     they have an ordinary sky (SkyType.NORMAL)
     * @param isSuppressed another effect draws the sky or hides it, or the camera sees none
     */
    public static SkyWay skyWay(boolean isOverworlds, boolean isNormal, boolean isSuppressed) {
        if (isSuppressed) {
            return SkyWay.LEFT;
        }
        if (isOverworlds) {
            return SkyWay.IN_PLACE;
        }
        return isNormal ? SkyWay.RING_ADDED : SkyWay.LEFT;
    }

    /** How many times vanilla's speed the clouds race at. */
    public static float cloudSpeed(float strength) {
        return 1.0F + (CLOUD_SPEED - 1.0F) * Math.max(0.0F, Math.min(1.0F, strength));
    }

    /** The game time between two ticks. In double: a float has no fraction left past 2^23 ticks (about 5 days). */
    public static double gameTime(long ticks, float partialTick) {
        return (double) ticks + partialTick;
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

    /** The stars' trail where the core draws vanilla's sky: the arc of TRAIL_TICKS at the rate, short enough to stay whole. */
    public static float starTrailDegrees(float dayTicksPerTick, float strength) {
        if (!(dayTicksPerTick > 0.0F)) {
            return 0.0F;
        }
        float arc = Math.min(360.0F, dayTicksPerTick * 360.0F / DAY_TICKS * TRAIL_TICKS);
        return Math.max(0.0F, Math.min(1.0F, strength)) * Math.min(LONGEST_STAR_TRAIL, arc);
    }

    /** How much of the day's mean the sky should show at {@code turnsPerSecond}: 0 up to 1 Hz, all of it from 2 Hz. */
    public static float averagingFor(double turnsPerSecond) {
        if (!(turnsPerSecond > 0.0D)) {
            return 0.0F;
        }
        return smooth((float) ((turnsPerSecond - AVERAGE_FROM_HZ) / (AVERAGE_FULL_HZ - AVERAGE_FROM_HZ)));
    }

    /** The averaging after {@code seconds} more of {@code turnsPerSecond}: it follows, never jumps. */
    public static float averaging(float previous, double turnsPerSecond, double seconds) {
        float wanted = averagingFor(turnsPerSecond);
        if (!(seconds > 0.0D)) {
            return previous;
        }
        float follow = (float) (1.0D - Math.exp(-seconds / AVERAGE_SECONDS));
        return previous + (wanted - previous) * follow;
    }

    /**
     * The day time shown after a frame of {@code elapsedTicks} at {@code rate} day ticks a tick, which the server's
     * {@code target} (its day time, run on through the tick) corrects: while time runs the shown time never runs back,
     * it only slows until the server catches up; while it stands it settles on the server's; a difference the rate
     * cannot explain is jumped.
     */
    public static double clockStep(double shown, double target, double rate, double elapsedTicks) {
        if (Double.isNaN(shown) || Double.isNaN(target)) {
            return target;
        }
        double elapsed = Math.max(0.0D, elapsedTicks);
        double speed = Math.max(0.0D, rate);
        double run = speed * elapsed;
        double behind = target - (shown + run);
        if (Math.abs(behind) > Math.max(LEAST_SNAP_TICKS, SNAP_STEPS * speed)) {
            return target;
        }
        double step = run + behind * (1.0D - Math.exp(-elapsed / CATCH_TICKS));
        return shown + (speed > 0.0D ? Math.max(0.0D, step) : step);
    }

    /** The ticks a frame lasts, eased, which with the rate is the span a frame keeps. */
    public static double frameTicks(double previous, double elapsedTicks) {
        double elapsed = Math.max(0.0D, Math.min(LONGEST_FRAME_TICKS, elapsedTicks));
        if (Double.isNaN(previous)) {
            return elapsed;
        }
        return previous + (elapsed - previous) * FRAME_EASE;
    }

    /**
     * The tail after {@code seconds} more: the day ticks that pass while an eye keeps what it sees. It follows a change of speed as
     * quickly as an eye forgets.
     */
    public static double tail(double previous, double turnsPerSecond, double seconds) {
        double wanted = Math.max(0.0D, turnsPerSecond) * SkyCycle.DAY_TICKS * PERSISTENCE_SECONDS;
        if (Double.isNaN(previous)) {
            return wanted;
        }
        return previous + (wanted - previous) * (1.0D - Math.exp(-Math.max(0.0D, seconds) / PERSISTENCE_SECONDS));
    }

    /** The turns a second a tail stands for. */
    public static double tailHz(double tail) {
        return tail / (SkyCycle.DAY_TICKS * PERSISTENCE_SECONDS);
    }

    /**
     * How much of what an eye keeps falls into the time since {@code since} day ticks ago, over all the days it still remembers: 0 for
     * now, 1 for the whole last day, below 0 for a place the body comes to only then. What an eye keeps fades away evenly in time; the
     * difference of two of these is how long, by its own measure, it has seen the body between two places.
     *
     * @param since -DAY_TICKS to DAY_TICKS
     * @param even  0 to 1: how far the days run into one another ({@link #evenness})
     */
    public static double seen(double since, double tail, double even) {
        double kept = Math.max(1.0D, tail);
        double day = Math.exp(-SkyCycle.DAY_TICKS / kept);
        double fading = (since >= 0.0D ? 1.0D - Math.exp(-since / kept) : day - Math.exp(-(SkyCycle.DAY_TICKS + since) / kept)) / (1.0D - day);
        return fading + (since / SkyCycle.DAY_TICKS - fading) * even;
    }

    /** How far a trail has gone over into the even ring, 0 to 1. */
    public static float evenness(double turnsPerSecond) {
        return smooth((float) ((turnsPerSecond - EVEN_FROM_HZ) / (EVEN_FULL_HZ - EVEN_FROM_HZ)));
    }

    /** How far a body has become the round trail of its motion, 0 to 1. */
    public static float roundness(double turnsPerSecond) {
        double reach = Math.max(0.0D, turnsPerSecond) * PERSISTENCE_SECONDS * Math.PI * 2.0D;
        return smooth((float) ((reach - ROUND_FROM) / (ROUND_FULL - ROUND_FROM)));
    }

    /**
     * How much more light a trail is shown with than an eye would get of it, so that a whole ring still reads: a real sun is so bright
     * that its ring would be white too.
     *
     * @param coreRadians how wide the bright middle of the body is
     * @param power       0 for none to 1 for a ring as bright as the body
     */
    public static double trailGain(double turnsPerSecond, double coreRadians, double power) {
        double reach = Math.min(1.0D, Math.max(0.0D, turnsPerSecond) * PERSISTENCE_SECONDS) * Math.PI * 2.0D;
        return Math.pow(1.0D + reach / coreRadians, power);
    }

    /** How far the stars have become their trails, 0 to 1: up to a few degrees of trail they are the sky's own points. */
    public static float starTrailShare(double turnsPerSecond) {
        double reach = Math.max(0.0D, turnsPerSecond) * PERSISTENCE_SECONDS * Math.PI * 2.0D;
        return smooth((float) ((reach - STAR_TRAIL_FROM) / (STAR_TRAIL_FULL - STAR_TRAIL_FROM)));
    }

    /** How bright a star's trail is against the star itself: the longer, the fainter. */
    public static float starTrailLight(double turnsPerSecond) {
        float around = smooth((float) (Math.max(0.0D, turnsPerSecond) * PERSISTENCE_SECONDS));
        return starTrailShare(turnsPerSecond) * (STAR_ARC_LIGHT + (STAR_CIRCLE_LIGHT - STAR_ARC_LIGHT) * around);
    }

    /** How bright a star is among all the sky's, when a share of {@code rank} (0 to 1) of them is brighter. */
    public static float starLight(double rank) {
        return (float) (0.06D + 0.94D * Math.pow(1.0D - Math.max(0.0D, Math.min(1.0D, rank)), 9.0D));
    }

    /** The time of day a shader pack's sun rests at, in the afternoon, when its path is tilted by {@code tiltDegrees}. */
    public static float restTimeOfDay(double tiltDegrees) {
        double top = Math.max(1.0E-3D, Math.cos(Math.toRadians(tiltDegrees)));
        double fromTop = Math.acos(Math.min(1.0D, Math.sin(Math.toRadians(REST_HEIGHT_DEGREES)) / top));
        return (float) (Math.max(Math.toRadians(REST_LEAST_FROM_TOP_DEGREES), fromTop) / (Math.PI * 2.0D));
    }

    /** How many copies of the stars a frame's turn of {@code degrees} draws: one at rest. */
    public static int starCopies(float degrees) {
        if (!(degrees > STAR_SPACING)) {
            return 1;
        }
        return Math.min(MOST_STAR_COPIES, (int) Math.ceil(degrees / STAR_SPACING) + 1);
    }

    /** The share of the stars' light each of the copies over {@code degrees} takes. */
    public static float starShare(float degrees) {
        int copies = starCopies(degrees);
        if (copies == 1) {
            return 1.0F;
        }
        float gain = (float) Math.pow(Math.max(1.0F, degrees / STAR_CORE), EXPOSURE);
        float fade = 1.0F - smooth((degrees - STAR_FADE_FROM) / (STAR_GONE - STAR_FADE_FROM));
        return Math.min(1.0F, gain / copies) * fade;
    }

    /**
     * A clock's hand after {@code seconds}, in turns, following the sky's {@code turns}: with the day while it runs no
     * faster than DIAL_TURNS_PER_SECOND, at that speed beyond; whole turns it falls behind are dropped, and a day time
     * set back is jumped to.
     */
    public static double dialStep(double dial, double turns, double seconds) {
        if (Double.isNaN(dial) || Double.isNaN(turns)) {
            return turns;
        }
        double ahead = turns - dial;
        if (ahead < -1.0D) {
            return turns;
        }
        if (ahead >= 1.0D) {
            dial += Math.floor(ahead);
            ahead -= Math.floor(ahead);
        }
        double most = DIAL_TURNS_PER_SECOND * Math.max(0.0D, seconds);
        return dial + Math.max(-most, Math.min(most, ahead));
    }

    static float smooth(float value) {
        float clamped = value <= 0.0F ? 0.0F : Math.min(value, 1.0F);
        return clamped * clamped * (3.0F - 2.0F * clamped);
    }
}
