package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import java.util.Arrays;
import java.util.List;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The realistic FX's GPU budget (CANON-FX.md 12.7; the coordinator's thresholds and the smoke lane's measurements). The
 * GPU time of each frame's realistic pass is measured with timestamps read three frames later (the pipeline never
 * waits). 30 frames in a row over 1.0 ms take one step down: the volume layer a quarter smaller each way, at most 4
 * whirlwind and 2 dark fog volumes, 8 point lights. The step back up needs 60 frames in a row under 0.7 ms, the wait
 * since the step down, and a forecast of the full step's cost under 0.9 ms. Only the volume layer grows back with the
 * step (the frame copy, bloom and composite are the same at both), so the forecast is the rest of the pass as measured
 * plus the volume layer's time times its cost ratio of the two steps. That ratio depends on whether a volume cap
 * binds at the reduced step (as many whirlwind or dark fog volumes as it allows): then the volumes it dropped come
 * back too, and the floor is 3.4 (what the smoke lane measured in that case); otherwise only the target grows and the
 * floor is 2.5 (the largest it measured without a cap: 1.5-2.4). The ratio this client saw at its last step down wins
 * when larger, kept apart for the two cases; it is the medians of the 30 frames before and after the step down, so one
 * hitch among them (a driver stall, a garbage collection) cannot hold the step down for good. A caller that times
 * only the whole pass forecasts
 * the whole of it, at a floor of 2.2 (the most the whole pass was seen to change: 0.97-2.10). A step down within 60 s
 * of a step up is a bounce: each one doubles the wait (1 s, 2 s, 4 s ... at most 30 s); 60 s at the full step with no
 * bounce clears them. Frames with nothing in view are not drawn, so they are not measured.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxBudget {
    public static final float DOWN_MS = 1.0F;
    public static final int DOWN_FRAMES = 30;
    public static final float UP_MS = 0.7F;
    public static final int UP_FRAMES = 60;
    public static final float UP_FORECAST_MS = 0.9F;
    public static final float STEP_RATIO = 3.4F;
    public static final float STEP_RATIO_UNCAPPED = 2.5F;
    public static final float WHOLE_RATIO = 2.2F;
    /** Under this the volume layer counts as absent from a step's frames: no ratio is taken from them. */
    public static final float MIN_STEP_MS = 0.02F;
    public static final double BASE_WAIT_S = 1.0;
    public static final double MAX_WAIT_S = 30.0;
    public static final double BOUNCE_WINDOW_S = 60.0;
    public static final double STABLE_S = 60.0;
    public static final int[] WHIRLWIND_VOLUMES = {6, 4};
    public static final int[] DARK_FOG_VOLUMES = {4, 2};
    public static final int[] LIGHTS = {16, 8};
    /**
     * The items' volume programs the caps count (the smoke lane's RealWhirlwind.FUNNEL, LEAD and MINI, the mini tornado
     * counting as a whirlwind; RealDarkFog.FOG).
     */
    public static final List<String> WHIRLWIND_PROGRAMS = List.of("whirlwind", "whirlwind_lead", "whirlwind_mini");
    public static final List<String> DARK_FOG_PROGRAMS = List.of("darkfog");
    private static final int RING = 4;
    private static final int Q = 4;

    private int step;
    private int over;
    private double overSum;
    private double overStepSum;
    private boolean overSplit = true;
    private boolean overCapped;
    private int under;
    private double underSum;
    private double underStepSum;
    private boolean underSplit = true;
    private boolean underCapped;
    private boolean changed;
    private float lastMs = -1.0F;
    private double downAt = Double.NEGATIVE_INFINITY;
    private double upAt = Double.NEGATIVE_INFINITY;
    private int bounces;
    private final float[] overMs = new float[DOWN_FRAMES];
    private final float[] overStepMs = new float[DOWN_FRAMES];
    private final float[] afterMs = new float[DOWN_FRAMES];
    private final float[] afterStepMs = new float[DOWN_FRAMES];
    private double beforeMean;
    private double beforeStepMean = -1.0;
    private int afterCount;
    private double afterSum;
    private double afterStepSum;
    private boolean afterSplit = true;
    private boolean afterCapped;
    private float liveRatio;
    private float liveRatioUncapped;
    private float liveWholeRatio;

    // per slot: the pass's start, the volume layer's start and end, the pass's end
    private final int[] queries = new int[RING * Q];
    private final boolean[] pending = new boolean[RING];
    private final boolean[] stepTimed = new boolean[RING];
    private final boolean[] cappedAt = new boolean[RING];
    private int slot;

    public int step() {
        return step;
    }

    public float lastMs() {
        return lastMs;
    }

    /** Frames in a row under 0.7 ms at the reduced step (the step up needs 60). */
    public int under() {
        return under;
    }

    public int bounces() {
        return bounces;
    }

    /** The wait at the reduced step before a step up may come: 1 s doubled per bounce, at most 30 s. */
    public double waitSeconds() {
        return Math.min(BASE_WAIT_S * Math.pow(2.0, bounces), MAX_WAIT_S);
    }

    /** The volume layer's cost ratio of the two steps the forecast uses while a volume cap binds. */
    public float ratio() {
        return Math.max(STEP_RATIO, liveRatio);
    }

    /** The same while no volume cap binds. */
    public float ratioUncapped() {
        return Math.max(STEP_RATIO_UNCAPPED, liveRatioUncapped);
    }

    /** A volume cap of this step binds the batch: as many whirlwind or dark fog volumes as it allows. */
    public boolean capped(RealFxBatch batch) {
        return batch.passes(RealFxBatch.Layer.VOLUME, WHIRLWIND_PROGRAMS) >= maxWhirlwindVolumes()
                || batch.passes(RealFxBatch.Layer.VOLUME, DARK_FOG_PROGRAMS) >= maxDarkFogVolumes();
    }

    /** The whole pass's ratio, for a caller that times only the whole pass. */
    public float wholeRatio() {
        return Math.max(WHOLE_RATIO, liveWholeRatio);
    }

    /**
     * The full step's cost forecast from the frames under 0.7 ms at the reduced step: the rest of the pass plus the
     * volume layer times its ratio; with no split, the whole pass times the whole pass's ratio.
     */
    public double forecast() {
        if (under == 0) {
            return Double.POSITIVE_INFINITY;
        }
        if (underSplit) {
            return (underSum - underStepSum) / under + underStepSum / under * (underCapped ? ratio() : ratioUncapped());
        }
        return underSum / under * wholeRatio();
    }

    /** True once after the step changed. */
    public boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    public int maxWhirlwindVolumes() {
        return WHIRLWIND_VOLUMES[step];
    }

    public int maxDarkFogVolumes() {
        return DARK_FOG_VOLUMES[step];
    }

    public int lightCap() {
        return LIGHTS[step];
    }

    /** One frame's GPU time with no split (the whole pass only), at {@code seconds} (any steady clock). */
    public void sample(float ms, double seconds) {
        sample(ms, -1.0F, seconds);
    }

    /**
     * One frame's GPU time and the part of it the volume layer took ({@code stepMs}; 0 when it was not drawn, below 0
     * when not timed), at {@code seconds} (any steady clock).
     */
    public void sample(float ms, float stepMs, double seconds) {
        sample(ms, stepMs, true, seconds);
    }

    /** The same, saying whether a volume cap bound that frame ({@link #capped}). */
    public void sample(float ms, float stepMs, boolean capped, double seconds) {
        lastMs = ms;
        boolean split = stepMs >= 0.0F;
        if (step == 0) {
            if (bounces > 0 && seconds - upAt >= STABLE_S) {
                bounces = 0;
            }
            if (ms > DOWN_MS) {
                overMs[over] = ms;
                overStepMs[over] = stepMs;
                over++;
                overSum += ms;
                overCapped |= capped;
                if (split) {
                    overStepSum += stepMs;
                } else {
                    overSplit = false;
                }
            } else {
                clearOver();
            }
            if (over >= DOWN_FRAMES) {
                if (seconds - upAt < BOUNCE_WINDOW_S) {
                    bounces++;
                }
                beforeMean = median(overMs, over);
                beforeStepMean = overSplit ? median(overStepMs, over) : -1.0;
                afterCount = 0;
                afterSum = 0.0;
                afterStepSum = 0.0;
                afterSplit = true;
                afterCapped = false;
                step = 1;
                downAt = seconds;
                clearOver();
                clearUnder();
                changed = true;
            }
            return;
        }
        if (afterCount < DOWN_FRAMES) {
            afterSum += ms;
            afterCapped |= capped;
            if (split) {
                afterStepSum += stepMs;
            } else {
                afterSplit = false;
            }
            afterMs[afterCount] = ms;
            afterStepMs[afterCount] = stepMs;
            if (++afterCount == DOWN_FRAMES) {
                double afterWhole = median(afterMs, afterCount);
                if (afterWhole > 0.0) {
                    liveWholeRatio = (float) (beforeMean / afterWhole);
                }
                // the volume layer's own ratio, from frames where it was drawn at both steps
                double afterStep = median(afterStepMs, afterCount);
                if (afterSplit && beforeStepMean >= MIN_STEP_MS && afterStep >= MIN_STEP_MS) {
                    if (afterCapped) {
                        liveRatio = (float) (beforeStepMean / afterStep);
                    } else {
                        liveRatioUncapped = (float) (beforeStepMean / afterStep);
                    }
                }
            }
        }
        if (ms < UP_MS) {
            under++;
            underSum += ms;
            underCapped |= capped;
            if (split) {
                underStepSum += stepMs;
            } else {
                underSplit = false;
            }
        } else {
            clearUnder();
        }
        if (under >= UP_FRAMES && seconds - downAt >= waitSeconds() && forecast() < UP_FORECAST_MS) {
            step = 0;
            upAt = seconds;
            clearOver();
            clearUnder();
            changed = true;
        }
    }

    /** The median of the first n values. */
    static double median(float[] values, int n) {
        float[] v = Arrays.copyOf(values, n);
        Arrays.sort(v);
        return n % 2 == 1 ? v[n / 2] : (v[n / 2 - 1] + v[n / 2]) * 0.5;
    }

    private void clearOver() {
        over = 0;
        overSum = 0.0;
        overStepSum = 0.0;
        overSplit = true;
        overCapped = false;
    }

    private void clearUnder() {
        under = 0;
        underSum = 0.0;
        underStepSum = 0.0;
        underSplit = true;
        underCapped = false;
    }

    public void reset() {
        step = 0;
        clearOver();
        clearUnder();
        lastMs = -1.0F;
        changed = false;
        downAt = Double.NEGATIVE_INFINITY;
        upAt = Double.NEGATIVE_INFINITY;
        bounces = 0;
        afterCount = 0;
        afterSum = 0.0;
        afterStepSum = 0.0;
        afterSplit = true;
        beforeStepMean = -1.0;
        afterCapped = false;
        liveRatio = 0.0F;
        liveRatioUncapped = 0.0F;
        liveWholeRatio = 0.0F;
    }

    // ---- the GPU timestamps (render thread) ----

    /** Before the realistic pass, with whether a volume cap binds it: a timestamp; the oldest frame in is read first. */
    public void begin(boolean capped) {
        if (queries[0] == 0) {
            glGenQueries(queries);
        }
        int read = (slot + 1) % RING;
        if (pending[read] && glGetQueryObjecti(queries[read * Q + 3], GL_QUERY_RESULT_AVAILABLE) == GL_TRUE) {
            long t0 = glGetQueryObjecti64(queries[read * Q], GL_QUERY_RESULT);
            long t3 = glGetQueryObjecti64(queries[read * Q + 3], GL_QUERY_RESULT);
            float stepMs = 0.0F;
            if (stepTimed[read]) {
                stepMs = (glGetQueryObjecti64(queries[read * Q + 2], GL_QUERY_RESULT)
                        - glGetQueryObjecti64(queries[read * Q + 1], GL_QUERY_RESULT)) / 1.0E6F;
            }
            pending[read] = false;
            sample((t3 - t0) / 1.0E6F, stepMs, cappedAt[read], System.nanoTime() / 1.0E9);
        }
        stepTimed[slot] = false;
        cappedAt[slot] = capped;
        glQueryCounter(queries[slot * Q], GL_TIMESTAMP);
    }

    /** Before the volume layer (RealFxRenderer, while this budget times the pass). */
    public void stepBegin() {
        glQueryCounter(queries[slot * Q + 1], GL_TIMESTAMP);
    }

    /** After the volume layer. */
    public void stepEnd() {
        glQueryCounter(queries[slot * Q + 2], GL_TIMESTAMP);
        stepTimed[slot] = true;
    }

    /** After the realistic pass. */
    public void end() {
        glQueryCounter(queries[slot * Q + 3], GL_TIMESTAMP);
        pending[slot] = true;
        slot = (slot + 1) % RING;
    }

    public void close() {
        if (queries[0] != 0) {
            glDeleteQueries(queries);
            Arrays.fill(queries, 0);
        }
        Arrays.fill(pending, false);
        Arrays.fill(stepTimed, false);
    }
}
