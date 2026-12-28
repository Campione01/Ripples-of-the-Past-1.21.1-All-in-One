package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/**
 * The time-flow editor's numbers and word choices, free of rendering so they can be checked on their own: a rate as
 * the page writes it (eighths below 1x as fractions, "×3/8"; above, plain decimals, "×2.125"), the same without its
 * sign for a sentence, an area's side, a field in his list, and which line names a refusal. Pure.
 */
public final class TimeFlowText {
    private TimeFlowText() {}

    /** A rate: "×1/8" ... "×7/8" below one, "×1", "×2", "×2.125" from one up. */
    public static String rate(float multiplier) {
        if (multiplier > 0F && multiplier < 1F) {
            int eighths = Math.round(multiplier * 8F);
            if (Math.abs(eighths / 8F - multiplier) < 1e-6F && eighths > 0) {
                int gcd = gcd(eighths, 8);
                return "×" + eighths / gcd + "/" + 8 / gcd;
            }
        }
        return "×" + trim(multiplier);
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    /** The rate without its sign, for a sentence: "3/8", "1/2", "2", "2.125". */
    public static String amount(float multiplier) {
        return rate(multiplier).substring(1);
    }

    /** At most three decimals, none when whole: 2 -> "2", 2.5 -> "2.5", 2.125 -> "2.125". */
    public static String trim(double value) {
        if (value == Math.rint(value)) {
            return Long.toString((long) value);
        }
        String s = String.format(Locale.ROOT, "%.3f", value);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /** The side of an area of {@code radius} chunks around the centre chunk, in chunks. */
    public static int side(int radius) {
        return 2 * Math.max(0, radius) + 1;
    }

    /** The scope's word, its key under gui.rotp_twoh.timeflow.scope. */
    public static String scopeKey(Scope scope) {
        return "gui.rotp_twoh.timeflow.scope." + scope.name().toLowerCase(Locale.ROOT);
    }

    /** A field in his list, its radius in blocks: "Area (48 block radius) · ×2", "Dark Dimension · ×1/2", "Universe · ×4". */
    public static Component summary(TimeFlowSpec spec) {
        Component scope = spec.scope() == Scope.AREA
                ? Component.translatable("gui.rotp_twoh.timeflow.scope.area_r", spec.radiusChunks() * 16)
                : Component.translatable(scopeKey(spec.scope()));
        return Component.translatable("gui.rotp_twoh.timeflow.field.line", scope, rate(spec.multiplier()));
    }

    /**
     * The line that names a refusal. LIMIT_REACHED covers three things on the server (the rate over its maximum, the
     * radius past his parts' limit, no room for another field), told apart here by the limits he was sent.
     */
    public static String codeKey(Code code, float multiplier, int radius, Scope scope, TwohTimeFlow.Limits limits) {
        String base = "gui.rotp_twoh.timeflow.code.";
        return switch (code) {
            case LIMIT_REACHED -> multiplier > limits.maximum() ? base + "rate_over"
                    : scope == Scope.AREA && radius > limits.areaRadiusChunks() ? base + "radius_over"
                    : base + "no_room";
            case CORPSE_ALL_NINE_REQUIRED -> base + "all_nine";
            case TARGET_LOST -> scope == Scope.REALM ? base + "realm_gone" : base + "moved";
            case DISABLED -> base + "disabled";
            case NO_PERMISSION -> base + "no_permission";
            case WRONG_TARGET -> base + "refused";
            case OFFLINE -> base + "offline";
            default -> "overwrite.rotp_twoh.state." + code.name().toLowerCase(Locale.ROOT);
        };
    }

    /** The line that says why a scope is locked, by the parts the server counted for its limits. */
    public static String lockKey(Scope scope, TwohTimeFlow.Limits limits) {
        String base = "gui.rotp_twoh.timeflow.lock.";
        if (!limits.available()) {
            return "gui.rotp_twoh.timeflow.code.disabled";
        }
        return switch (scope) {
            case REALM -> base + "realm";
            case DIMENSION, UNIVERSE -> limits.absorbedParts() < CorpsePower.PARTS ? base + "all_nine" : base + "not_here";
            default -> base + "not_here";
        };
    }
}
