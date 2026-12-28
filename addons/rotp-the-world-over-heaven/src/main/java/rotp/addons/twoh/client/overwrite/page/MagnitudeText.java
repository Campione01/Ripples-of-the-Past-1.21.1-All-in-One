package rotp.addons.twoh.client.overwrite.page;

import java.util.Locale;

import rotp.addons.twoh.client.overwrite.BodySize;
import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowText;

/**
 * A magnitude as the stepper shows it, by its unit: a signed percent, a level in Roman numerals, the body size's factor,
 * or a number.
 */
public final class MagnitudeText {
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    private MagnitudeText() {}

    public static String format(Magnitude magnitude, double value) {
        return switch (magnitude.unit()) {
            case "percent" -> (value > 0 ? "+" : "") + whole(value) + "%";
            case BodySize.UNIT -> BodySize.text(value);
            case "level" -> {
                long level = Math.round(value);
                yield level >= 1 && level <= ROMAN.length ? ROMAN[(int) level - 1] : Long.toString(level);
            }
            // a time rate as the time-flow page writes it: ×1/8, ×4
            case "multiplier" -> value <= 0 ? "×0" : TimeFlowText.rate((float) value);
            case "factor" ->String.format(Locale.ROOT, "×%.2f", value).replaceAll("0+$", "").replaceAll("\\.$",
                    "");
            default -> whole(value);
        };
    }

    /**
     * As the slider shows it: an amount kept in ticks reads in seconds (the unit's name says seconds), to two decimals
     * so that one tick (0.05 s) apart never reads the same.
     */
    public static String slider(Magnitude magnitude, double value) {
        return "ticks".equals(magnitude.unit()) ? whole(value / 20.0, 2) : format(magnitude, value);
    }

    static String whole(double value) {
        return whole(value, 1);
    }

    private static String whole(double value, int decimals) {
        if (!Double.isFinite(value)) {
            return Double.isNaN(value) ? "?" : value > 0 ? "∞" : "-∞";
        }
        if (Math.abs(value) >= 1.0E15) {
            return String.format(Locale.ROOT, "%.3g", value);
        }
        if (value == Math.rint(value)) {
            return Long.toString((long) value);
        }
        String text = String.format(Locale.ROOT, "%." + decimals + "f", value);
        return decimals == 1 ? text : text.replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
