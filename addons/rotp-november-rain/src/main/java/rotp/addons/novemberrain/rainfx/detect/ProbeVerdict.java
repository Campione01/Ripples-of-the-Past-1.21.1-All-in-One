package rotp.addons.novemberrain.rainfx.detect;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.novemberrain.rainfx.detect.WeatherVisibility.Verdict;

/**
 * The pixel probe's decision, pure (the client's ScopeProbe records the samples): per cycle, a point shows the streaks
 * when either of its last two frames with them differs from the mean of the two without by more than both a floor and
 * three times the scene's own noise (the change between the two frames without; the streaks scroll, so the frames with
 * them differ by design); a cycle is visible with enough such points; two visible counted cycles say VISIBLE, two
 * others HIDDEN. Unsteady cycles (the camera moved) do not count.
 */
public final class ProbeVerdict {
    public static final float MIN_DIFF = 6.0F / 255.0F;
    public static final float NOISE_FACTOR = 3.0F;
    public static final int MIN_POINTS = 3;
    public static final int CYCLES_NEEDED = 2;
    /** Cycles recorded at most, steady or not. */
    public static final int MAX_CYCLES = 6;

    /** One cycle: whether the camera held still, and each point's luminance in the last two frames of each block. */
    public record Cycle(boolean steady, float[] on5, float[] on6, float[] off5, float[] off6) {}

    private ProbeVerdict() {}

    /** The verdict of the cycles so far, or null while none is reached. */
    @Nullable
    public static Verdict evaluate(List<Cycle> cycles) {
        int counted = 0;
        int visible = 0;
        for (int c = 0; c < cycles.size() && c < MAX_CYCLES; c++) {
            Cycle cycle = cycles.get(c);
            if (!cycle.steady()) {
                continue;
            }
            counted++;
            if (visible(cycle)) {
                visible++;
            }
            if (visible >= CYCLES_NEEDED) {
                return Verdict.VISIBLE;
            }
            if (counted - visible >= CYCLES_NEEDED) {
                return Verdict.HIDDEN;
            }
        }
        return null;
    }

    /** Whether at least MIN_POINTS points changed beyond the floor and the scene's noise once the columns were drawn. */
    public static boolean visible(Cycle cycle) {
        int points = 0;
        for (int p = 0; p < cycle.on5().length; p++) {
            float off = (cycle.off5()[p] + cycle.off6()[p]) * 0.5F;
            float change = Math.max(Math.abs(cycle.on5()[p] - off), Math.abs(cycle.on6()[p] - off));
            float noise = Math.abs(cycle.off5()[p] - cycle.off6()[p]);
            if (change >= Math.max(MIN_DIFF, NOISE_FACTOR * noise)) {
                points++;
            }
        }
        return points >= MIN_POINTS;
    }
}
