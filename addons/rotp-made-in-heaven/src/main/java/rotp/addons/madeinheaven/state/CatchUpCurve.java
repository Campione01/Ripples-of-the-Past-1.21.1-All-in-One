package rotp.addons.madeinheaven.state;

/**
 * The new universe's catch-up to T0 (owner, rounds 3 and 4). The date climbs through the acceleration's own phases
 * (10 x phase day-time ticks a tick, a new phase every 150 ticks, as the climb), keeps growing past them with no
 * plateau, by {@code growth} per phase, and comes down through the same phases in reverse to stop exactly on T0. Only
 * the date follows the curve; the world's tick multiplier is the climb's for the phase, at most
 * {@link TimeLagRates#MAX_MULTIPLIER}, and the governor may lower it further.
 * <p>
 * A curve is a pure function of its distance, growth and phase length, which the saved record keeps, so a restart
 * continues it tick for tick. Plain arithmetic, so the contract runs it.
 */
public final class CatchUpCurve {
    public static final int PHASE_TICKS = 150;
    public static final int DAY_TIME_PER_PHASE = 10;
    /** The climb's phases, 1 to 31, keep the climb's linear rates. */
    public static final int LINEAR_PHASES = TimeLagRates.LAST_PHASE + 1;
    public static final double DEFAULT_GROWTH = 1.1D;
    public static final double MIN_GROWTH = 1.05D;
    public static final double MAX_GROWTH = 8.0D;
    public static final int MIN_PHASE_TICKS = 10;
    public static final int TICKS_PER_MINUTE = 1200;

    private final long distance;
    private final double growth;
    private final int phaseTicks;
    private final int peak;
    private final double[] ascent;
    private final double total;
    private final double scale;
    private final long length;

    private CatchUpCurve(long distance, double growth, int phaseTicks) {
        this.distance = Math.max(0L, distance);
        this.growth = Math.min(MAX_GROWTH, Math.max(MIN_GROWTH, growth));
        this.phaseTicks = Math.max(1, phaseTicks);
        if (this.distance == 0L) {
            peak = 0;
            ascent = new double[] {0.0D};
            total = 0.0D;
            scale = 0.0D;
            length = 0L;
            return;
        }
        double sum = 0.0D;
        int phases = 0;
        while (2.0D * this.phaseTicks * (sum + rate(phases + 1)) <= this.distance) {
            sum += rate(++phases);
        }
        peak = Math.max(1, phases);
        ascent = new double[peak + 1];
        for (int phase = 1; phase <= peak; phase++) {
            ascent[phase] = ascent[phase - 1] + (double) this.phaseTicks * rate(phase);
        }
        total = 2.0D * ascent[peak];
        // at most the next phase's share above 1 (below 1 only when even one phase is too much)
        scale = this.distance / total;
        length = 2L * peak * this.phaseTicks;
    }

    /** The curve to T0 from {@code distance} day-time ticks behind it, at most {@code maxTicks} long (0: no limit). */
    public static CatchUpCurve plan(long distance, long maxTicks) {
        CatchUpCurve faithful = of(distance, DEFAULT_GROWTH, PHASE_TICKS);
        if (maxTicks <= 0L || faithful.length <= maxTicks) {
            return faithful;
        }
        CatchUpCurve fastest = of(distance, MAX_GROWTH, PHASE_TICKS);
        if (fastest.length > maxTicks) {
            // Even the steepest growth is too long (a cap under the climb's own 7.75 minutes): shorter phases.
            int ticks = PHASE_TICKS;
            CatchUpCurve curve = fastest;
            while (curve.length > maxTicks && ticks > MIN_PHASE_TICKS) {
                ticks = (int) Math.max(MIN_PHASE_TICKS,
                        Math.min(ticks - 1L, (long) ticks * maxTicks / curve.length));
                curve = of(distance, MAX_GROWTH, ticks);
            }
            return curve;
        }
        double low = DEFAULT_GROWTH;
        double high = MAX_GROWTH;
        for (int step = 0; step < 48; step++) {
            double middle = (low + high) / 2.0D;
            if (of(distance, middle, PHASE_TICKS).length <= maxTicks) {
                high = middle;
            }
            else {
                low = middle;
            }
        }
        return of(distance, high, PHASE_TICKS);
    }

    public static CatchUpCurve of(long distance, double growth, int phaseTicks) {
        return new CatchUpCurve(distance, growth, phaseTicks);
    }

    /** Day-time ticks a tick in this phase before the scale: the climb's 10 x phase, then growth per phase. */
    double rate(int phase) {
        if (phase <= LINEAR_PHASES) {
            return (double) DAY_TIME_PER_PHASE * phase;
        }
        return (double) DAY_TIME_PER_PHASE * LINEAR_PHASES * Math.pow(growth, phase - LINEAR_PHASES);
    }

    public long distance() {
        return distance;
    }

    public double growth() {
        return growth;
    }

    public int phaseTicks() {
        return phaseTicks;
    }

    /** The highest phase, reached at the middle of the curve. */
    public int peakPhase() {
        return peak;
    }

    /** Ticks from the first step to T0. */
    public long length() {
        return length;
    }

    /** How far the date has come after {@code tick} ticks: 0 at the start, exactly the distance at the end. */
    public long position(long tick) {
        if (tick <= 0L) {
            return 0L;
        }
        if (tick >= length) {
            return distance;
        }
        return Math.min(distance, (long) Math.floor(scale * unscaled(tick)));
    }

    /** The day-time step of the tick that follows {@code tick} ticks. */
    public long step(long tick) {
        return position(tick + 1L) - position(tick);
    }

    private double unscaled(long tick) {
        long half = (long) peak * phaseTicks;
        if (tick > half) {
            return total - unscaled(length - tick);
        }
        int done = (int) (tick / phaseTicks);
        long into = tick % phaseTicks;
        return done >= peak ? ascent[peak] : ascent[done] + into * rate(done + 1);
    }

    /** The phase the tick after {@code tick} ticks runs in: 1 rising to the peak and back to 1; 0 outside the curve. */
    public int phase(long tick) {
        if (tick < 0L || tick >= length) {
            return 0;
        }
        long half = (long) peak * phaseTicks;
        return tick < half
                ? (int) (tick / phaseTicks) + 1
                : peak - (int) ((tick - half) / phaseTicks);
    }

    /** The phase the rest of the mod sees (the owner's boosts, the sky): the curve's, at most the climb's top. */
    public int worldPhase(long tick) {
        return Math.min(phase(tick), LINEAR_PHASES);
    }

    /** The world-tick multiplier of that phase, as during the climb: 2 to 20, never more. */
    public int worldMultiplier(long tick) {
        return Math.min(TimeLagRates.MAX_MULTIPLIER, TimeLagRates.lagMultiplier(worldPhase(tick)));
    }
}
