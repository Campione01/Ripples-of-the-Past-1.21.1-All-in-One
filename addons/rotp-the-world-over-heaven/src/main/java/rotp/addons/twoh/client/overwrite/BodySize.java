package rotp.addons.twoh.client.overwrite;

import java.util.Locale;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;

import net.minecraft.resources.ResourceLocation;

/**
 * The body size overwrite on the Truth Page (limits\size\HANDOFF-CLIENT.md): the server's magnitude stays a signed
 * percent (the size is 1 + percent / 100), the page shows it as a size factor from ×0.0625 to ×16 under its own unit,
 * and its slider runs on the factor's logarithm so a half and a double sit as far from ×1. Pure.
 */
public final class BodySize {
    public static final ResourceLocation ID = TheWorldOverHeavenAddon.id("attr/scale");
    /** The page's own unit for it, never sent: limit lines and the stepper read it as a factor. */
    public static final String UNIT = "scale";
    /** The Pehkui scale type the server registers for this overwrite alone. */
    public static final ResourceLocation SCALE_TYPE = TheWorldOverHeavenAddon.id("overwrite_body_scale");

    private BodySize() {}

    public static boolean is(ResourceLocation id) {
        return ID.equals(id);
    }

    public static boolean is(OpDef op) {
        return op != null && is(op.id());
    }

    /** The unit the page shows an operation's magnitude in: the size's factor, everything else as sent. */
    public static String unitFor(ResourceLocation id, String unit) {
        return is(id) && "percent".equals(unit) ? UNIT : unit;
    }

    public static double factor(double percent) {
        return 1 + percent / 100;
    }

    public static double percent(double factor) {
        return (factor - 1) * 100;
    }

    /** "×2", "×0.5", "×0.0625", "×1.0125": four decimals at most, trailing zeros dropped. */
    public static String text(double percent) {
        String s = String.format(Locale.ROOT, "%.4f", factor(percent)).replaceAll("0+$", "").replaceAll("\\.$", "");
        return "×" + s;
    }

    /** Where a magnitude sits on the slider (0..1), by the factor's logarithm. */
    public static double frac(Magnitude mag, double percent) {
        double lo = log2(factor(mag.min()));
        double hi = log2(factor(mag.max()));
        if (!(hi > lo)) {
            return 1;
        }
        return Math.max(0, Math.min(1, (log2(factor(percent)) - lo) / (hi - lo)));
    }

    /** The magnitude at a place on the slider, on the catalogue's step. */
    public static double at(Magnitude mag, double frac) {
        double lo = log2(factor(mag.min()));
        double hi = log2(factor(mag.max()));
        double f = Math.pow(2, lo + Math.max(0, Math.min(1, frac)) * (hi - lo));
        return mag.clamp(percent(f));
    }

    /** A larger size than the target has now: the server may move it to open space first. */
    public static boolean grows(double percent) {
        return percent > 0;
    }

    private static double log2(double v) {
        return Math.log(Math.max(v, 1e-9)) / Math.log(2);
    }
}
