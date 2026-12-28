package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.BodySize;
import rotp.addons.twoh.client.overwrite.IndividualTime;
import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;

/**
 * The way from the least an amount may be to the most: where a value lies on it, 0 to 1, and which value a place on it
 * is. A size and a time rate lie by their logarithm, so that a half and a double are as far from the ordinary one.
 *
 * @param time what the individual time's rate may be on its target; null for any other amount
 */
record AmountScale(Magnitude range, @Nullable IndividualTime.Range time) {
    static AmountScale of(Magnitude range) {
        return new AmountScale(range, null);
    }

    double fraction(double value) {
        return time != null ? IndividualTime.frac(time, value)
                : BodySize.UNIT.equals(range.unit()) ? BodySize.frac(range, value)
                : range.max() > range.min() ? (value - range.min()) / (range.max() - range.min()) : 1;
    }

    double at(double fraction) {
        return time != null ? IndividualTime.at(time, fraction)
                : BodySize.UNIT.equals(range.unit()) ? BodySize.at(range, fraction)
                : range.clamp(range.min() + fraction * (range.max() - range.min()));
    }

    /** The nearest value that may be written. */
    double hold(double value) {
        return time != null ? IndividualTime.snap(time, value) : range.clamp(value);
    }

    double nudge(double value, int steps) {
        return hold(SliderRange.nudge(range, value, steps));
    }

    /** The values worth a mark of their own on the way. */
    List<Double> marks() {
        return time != null ? IndividualTime.marks(time) : List.of();
    }
}
