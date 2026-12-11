package rotp.addons.tusk.util;

public final class LoveTrainBreachTiming {
    public static final int PHASE = 14;
    public static final int SLIT = 50;
    public static final int CHOMIMI = 73;
    public static final int OPEN = 87;
    public static final int END = 109;
    public static final float ANOMALY = timecode(1, 5);
    public static final float POSE2 = timecode(1, 6);
    public static final float POSE3 = timecode(1, 10);
    public static final float PUSH = timecode(2, 11);
    public static final float OPEN_CUE = CHOMIMI + timecode(0, 8);
    /** D4C's light bursts out of the opened wall three times, at OPEN, OPEN + 2 and OPEN + 4. */
    public static final int BURSTS = 3;
    public static final int BURST_SPACING = 2;

    /** How many bursts are due by this breach age. */
    public static int burstsDue(int age) {
        return age < OPEN ? 0 : Math.min(BURSTS, 1 + (age - OPEN) / BURST_SPACING);
    }

    /**
     * How many bursts a client that first sees the breach at this age has missed: their cue is past. A burst due on
     * that very tick is not missed; the later ones come at their own cues.
     */
    public static int burstsMissed(int age) {
        return age <= OPEN ? 0 : Math.min(BURSTS, (age - OPEN + BURST_SPACING - 1) / BURST_SPACING);
    }

    public static float timecode(int seconds, int frames) {
        return (seconds + frames / 12.0F) * 20.0F;
    }

    private static float ramp(float age, float from, float to) {
        float p = Math.max(0.0F, Math.min(1.0F, (age - from) / (to - from)));
        return p * p * (3.0F - 2.0F * p);
    }

    public static float spread(float age) {
        return ramp(age, 0.0F, 8.0F);
    }

    public static float barragePreparation(float age) {
        return ramp(age, 103.0F, END);
    }

    public static float opening(float age) {
        if (age >= OPEN_CUE - 3.0F) {
            return 0.12F + 0.88F * ramp(age, OPEN_CUE - 3.0F, OPEN_CUE);
        }
        float u = Math.max(0.0F, Math.min(1.0F, (age - PUSH) / (OPEN_CUE - 3.0F - PUSH)));
        float envelope = (float) Math.sin(Math.PI * u);
        envelope *= envelope;
        return 0.12F * ramp(age, PUSH, OPEN_CUE - 3.0F) + 0.025F * envelope * (float) Math.sin(Math.PI * 6 * u);
    }

    public static float gap(float age) {
        return 0.5F * ramp(age, SLIT, 55.0F) + 1.842F * opening(age);
    }

    public static float standDistance(float age) {
        return 2.06F + 0.07675F * opening(age);
    }

    public static float opacity(float age) {
        return 1.0F - ramp(age, OPEN, END);
    }

    public static float emerge(float age) {
        return ramp(age, SLIT, 58.0F);
    }

    private LoveTrainBreachTiming() {}
}
