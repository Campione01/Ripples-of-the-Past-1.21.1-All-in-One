package rotp.addons.twoh.client.overwrite.page;

import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;

/**
 * The amount an operation's slider offers: the operation's own range held to what the writer's Saint's Corpse allows now
 * and, for health, to the target's own maximum, so that every position of the slider is a value the server would write.
 */
public final class SliderRange {
    /** Above this maximum health a step is one point instead of half a point. */
    static final double FINE_HEALTH = 80;

    private SliderRange() {}

    /**
     * {@code corpse} is the writer's corpse values for the operation now ("min"/"max" in the operation's unit,
     * "min_health_fraction"/"max_health_fraction" of the target's maximum); {@code targetMaxHealth} is NaN when the
     * target has none. Null when nothing usable is left (an unbounded range).
     */
    @Nullable
    public static Magnitude narrow(@Nullable Magnitude own, Map<String, Double> corpse, double targetMaxHealth) {
        if (own == null) {
            return null;
        }
        double lo = own.min();
        double hi = own.max();
        double step = own.step();
        Double min = corpse.get("min");
        Double max = corpse.get("max");
        if (min != null && Double.isFinite(min)) {
            lo = Math.max(lo, min);
        }
        if (max != null && Double.isFinite(max)) {
            hi = Math.min(hi, max);
        }
        Double minShare = corpse.get("min_health_fraction");
        Double maxShare = corpse.get("max_health_fraction");
        if ((minShare != null || maxShare != null) && Double.isFinite(targetMaxHealth) && targetMaxHealth > 0) {
            if (minShare != null) {
                lo = Math.max(lo, minShare * targetMaxHealth);
            }
            hi = Math.min(hi, (maxShare != null ? maxShare : 1) * targetMaxHealth);
            step = Math.max(step, targetMaxHealth > FINE_HEALTH ? 1 : 0.5);
        }
        if (!Double.isFinite(lo) || !Double.isFinite(hi) || !Double.isFinite(hi - lo)) {
            return null;
        }
        if (hi < lo) {
            hi = lo;
        }
        Magnitude out = new Magnitude(lo, hi, step, lo, own.unit());
        return new Magnitude(lo, hi, step, out.clamp(own.initial()), own.unit());
    }

    /** One step of the slider's buttons and wheel: its own step, else a hundredth of the range. */
    public static double step(Magnitude m) {
        return m.step() > 0 ? m.step() : Math.max((m.max() - m.min()) / 100, Double.MIN_VALUE);
    }

    /** {@code value} moved by {@code steps} steps and held to the range. */
    public static double nudge(Magnitude m, double value, int steps) {
        return m.clamp(value + steps * step(m));
    }
}
