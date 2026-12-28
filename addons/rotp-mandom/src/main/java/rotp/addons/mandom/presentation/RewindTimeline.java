package rotp.addons.mandom.presentation;

/**
 * When each part of the rewind presentation plays, in client ticks (fractions allowed). The snap itself is never
 * delayed: everything here follows it.
 *
 * <p>The user: crown click and void sound at once; the watch near the crosshair (under a second, six backward
 * snaps of its second hand); the view retracing his own path for 1.2 s; on landing the three afterimages flow back
 * into him (0.4 s) and the block grid pulses out under his feet (0.6 s); the void fades out. Everyone tracking him
 * sees the afterimages and the pulse at the moment of the snap.
 */
public final class RewindTimeline {
    public static final float RETRACE_TICKS = 24.0F;
    /** The last part of the retrace eases from the recorded view into the live one. */
    public static final float LANDING_BLEND_FROM = 0.85F;
    /** History shorter than this is not worth a retrace: the view stays with the player. */
    public static final int MIN_RETRACE_SPAN = 8;

    public static final float AFTERIMAGE_TICKS = 8.0F;
    public static final float AFTERIMAGE_ALPHA = 0.45F;
    /** How long before the rewind each afterimage stood: two seconds, four seconds, and the origin. */
    public static final int[] AFTERIMAGE_AGE_TICKS = {0, 40, 80};

    public static final float PULSE_TICKS = 12.0F;
    public static final float PULSE_RADIUS = 9.0F;
    public static final float PULSE_BAND = 1.75F;

    public static final float WATCH_TICKS = 19.0F;
    public static final float WATCH_STEP_TICKS = 2.4F;
    public static final int WATCH_STEPS = 6;
    private static final float WATCH_FADE_IN = 1.2F;
    private static final float WATCH_FADE_OUT_FROM = 16.0F;
    private static final float WATCH_TRAIL_TICKS = 1.0F;

    public static final float VOID_VOLUME = 0.8F;
    public static final float VOID_FADE_TICKS = 16.0F;

    private RewindTimeline() {}

    /** Ticks of history behind the origin that the retracing view has reached. */
    public static float retraceAge(float elapsed, float span) {
        return span * RewindPath.smooth(elapsed / RETRACE_TICKS);
    }

    /** Weight of the live view: 0 for most of the retrace, 1 when it lands. */
    public static float landingBlend(float elapsed) {
        float progress = elapsed / RETRACE_TICKS;
        return RewindPath.smooth((progress - LANDING_BLEND_FROM) / (1.0F - LANDING_BLEND_FROM));
    }

    /** Path parameter where an afterimage starts: its age in ticks along a trace of {@code points} over span. */
    public static float afterimageStart(int afterimage, int span, int points) {
        if (span <= 0 || points < 2) {
            return 0.0F;
        }
        float fraction = Math.min(1.0F, AFTERIMAGE_AGE_TICKS[afterimage] / (float) span);
        return fraction * (points - 1);
    }

    /** Path parameter of an afterimage {@code age} ticks after it appeared: from its start into the body. */
    public static float afterimageAt(float start, int points, float age) {
        float end = points - 1;
        float progress = RewindPath.clamp01(age / AFTERIMAGE_TICKS);
        float eased = progress < 0.5F
                ? 4.0F * progress * progress * progress
                : 1.0F - (float) Math.pow(-2.0F * progress + 2.0F, 3.0D) / 2.0F;
        return start + (end - start) * eased;
    }

    public static float afterimageAlpha(float age) {
        float progress = age / AFTERIMAGE_TICKS;
        if (progress < 0.0F || progress >= 1.0F) {
            return 0.0F;
        }
        return AFTERIMAGE_ALPHA * (1.0F - RewindPath.smooth((progress - 0.55F) / 0.45F));
    }

    /** Radius of the pulse front in blocks: fast out of the feet, slowing at the edge. */
    public static float pulseFront(float age) {
        float progress = RewindPath.clamp01(age / PULSE_TICKS);
        float rest = 1.0F - progress;
        return PULSE_RADIUS * (1.0F - rest * rest);
    }

    public static float pulseFade(float age) {
        float progress = age / PULSE_TICKS;
        if (progress < 0.0F || progress >= 1.0F) {
            return 0.0F;
        }
        return 1.0F - RewindPath.smooth((progress - 0.5F) / 0.5F);
    }

    /**
     * Light of one block cell (CPU fallback of the pulse shader): bright while the front crosses it, a faint trace
     * behind, stepped to quarters so it reads as pixels, never a smooth gradient.
     */
    public static float pulseCell(float distance, float front) {
        float band = Math.max(0.0F, 1.0F - Math.abs(distance - front) / PULSE_BAND);
        float trail = distance < front ? 0.25F : 0.0F;
        float outer = RewindPath.clamp01((PULSE_RADIUS + 0.5F - distance) / 1.5F);
        float light = Math.max(band, trail) * outer;
        return (float) Math.floor(light * 4.0F + 0.5F) * 0.25F;
    }

    /** Backward snaps of the watch's second hand made so far, 0 to {@link #WATCH_STEPS}. */
    public static int watchStep(float age) {
        if (age < WATCH_STEP_TICKS) {
            return 0;
        }
        return Math.min(WATCH_STEPS, (int) (age / WATCH_STEP_TICKS));
    }

    public static float watchAlpha(float age) {
        if (age < 0.0F || age >= WATCH_TICKS) {
            return 0.0F;
        }
        if (age < WATCH_FADE_IN) {
            return age / WATCH_FADE_IN;
        }
        if (age > WATCH_FADE_OUT_FROM) {
            return (WATCH_TICKS - age) / (WATCH_TICKS - WATCH_FADE_OUT_FROM);
        }
        return 1.0F;
    }

    /** The hand's last position, still faintly there for a moment after each snap. */
    public static float watchTrailAlpha(float age) {
        int step = watchStep(age);
        if (step == 0 || age - step * WATCH_STEP_TICKS >= WATCH_TRAIL_TICKS) {
            return 0.0F;
        }
        return 0.4F * watchAlpha(age);
    }

    /** Volume of the void sound; {@code sinceLanding} is negative while the view still retraces. */
    public static float voidVolume(float sinceLanding) {
        if (sinceLanding <= 0.0F) {
            return VOID_VOLUME;
        }
        return VOID_VOLUME * Math.max(0.0F, 1.0F - sinceLanding / VOID_FADE_TICKS);
    }
}
