package rotp.addons.twoh.client.overwrite.page;

import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;
import rotp.core.api.overwrite.OperationSchema;

/**
 * The amount an operation's slider offers: the operation's own range held to what the writer's Saint's Corpse allows now
 * and, for health, to the target's own maximum, so that every position of the slider is a value the server would write.
 */
public final class SliderRange {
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
            hi = Math.min(hi, (maxShare != null ? maxShare : 1) * targetMaxHealth);
            if (minShare != null) {
                // the steps go on from here: from two and a half none of them would be a whole number
                lo = Math.max(lo, Math.min(hi, Math.ceil(minShare * targetMaxHealth)));
            }
        }
        if (!Double.isFinite(lo) || !Double.isFinite(hi) || !Double.isFinite(hi - lo)) {
            return null;
        }
        if (hi < lo) {
            hi = lo;
        }
        Magnitude out = new Magnitude(lo, hi, own.step(), lo, own.unit());
        return new Magnitude(lo, hi, own.step(), out.clamp(own.initial()), own.unit());
    }

    /** The number nearest to {@code value} that a provider's field takes: on its steps, not beyond either end. */
    static double nearest(OperationSchema.Magnitude field, double value) {
        double last = Math.floor((field.max() - field.min()) / field.step() + 1.0E-9);
        double steps = Math.max(0, Math.min(last, Math.rint((value - field.min()) / field.step())));
        return field.min() + steps * field.step();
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
