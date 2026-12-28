package rotp.addons.twoh.client.overwrite.race;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Code;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Field;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The race page's words. A race is named as its core or add-on names it (power.&lt;namespace&gt;.&lt;path&gt;; a human is
 * this add-on's own; the core names no zombie power, so the page's fallback stands in while a language lacks it); a
 * Spin lesson carries the Spin add-on's own name (rotp_spin.lesson.N); a refusal reads the overwrite states where they
 * say it already, else the race lane's own codes. Pure but for the language test, which the caller passes.
 */
public final class RaceText {
    /** The codes the overwrite states already word (ADDENDUM-57 strings: TARGET_LOST ... PROTECTED). */
    private static final List<Code> STATE_CODES = List.of(Code.TARGET_LOST, Code.OUT_OF_REACH, Code.CORPSE_LIMIT,
            Code.PVP_OFF, Code.IMMUNE, Code.PROTECTED);
    private static final String[] MODES = {"none", "wind", "heat", "light"};

    private RaceText() {}

    /** A race's name; {@code has} tells whether the language in use has a key. */
    public static Component race(ResourceLocation id, Predicate<String> has) {
        if (RaceModel.HUMAN.equals(id)) {
            return Component.translatable("power.rotp_twoh.human");
        }
        String key = "power." + id.getNamespace() + "." + id.getPath();
        if (has.test(key)) {
            return Component.translatable(key);
        }
        String fallback = "gui.rotp_twoh.race.fallback." + id.getNamespace() + "." + id.getPath();
        return has.test(fallback) ? Component.translatable(fallback)
                : Component.literal(OwText.words(id.toString()));
    }

    /** A training value as the page shows it. */
    public static Component value(Field field, double v) {
        int n = (int) Math.round(v);
        return switch (field) {
            case LESSON -> Component.translatable("gui.rotp_twoh.race.lesson", n,
                    Component.translatable("rotp_spin.lesson." + n));
            case FULL_POWER -> Component.translatable(n >= 1 ? "gui.rotp_twoh.race.vampire.full"
                    : "gui.rotp_twoh.race.vampire.fledgling");
            case STAGE -> Component.translatable("gui.rotp_twoh.race.stage", n);
            case MODE -> mode(n);
            case BREATHING -> Component.literal(trim(v));
            case TRAINING, RESOLVE -> Component.literal(trim(v) + "%");
            case XP -> Component.literal(String.format(Locale.ROOT, "%,d", (long) Math.floor(v)));
            default -> Component.literal(Integer.toString(n));
        };
    }

    public static Component mode(int mode) {
        return Component.translatable("gui.rotp_twoh.race.mode." + MODES[Math.max(0, Math.min(3, mode))]);
    }

    /** "Hamon strength 30 · Hamon control 20 · Breathing 50.5": a race's training now, in its fields' order. */
    public static Component summary(Map<Field, Double> values) {
        List<Component> parts = new ArrayList<>();
        for (Field f : Field.values()) {
            Double v = values.get(f);
            if (v == null) {
                continue;
            }
            parts.add(f == Field.FULL_POWER || f == Field.STAGE || f == Field.MODE || f == Field.LESSON ? value(f, v)
                    : Component.translatable("gui.rotp_twoh.race.field_value", Component.translatable(f.key()),
                            value(f, v)));
        }
        Component out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                out = out.copy().append(Component.literal(" · "));
            }
            out = out.copy().append(parts.get(i));
        }
        return out;
    }

    /** Why the server refused, or null when it did not. */
    @Nullable
    public static Component code(Code code) {
        if (code == Code.OK) {
            return null;
        }
        String lower = code.name().toLowerCase(Locale.ROOT);
        return Component.translatable(STATE_CODES.contains(code) ? "overwrite.rotp_twoh.state." + lower
                : "overwrite.rotp_twoh.race.code." + lower);
    }

    /** An operation's own name (the ADDENDUM-57 strings under overwrite.rotp_twoh.op.rotp_twoh.*). */
    public static Component op(String path) {
        return Component.translatable("overwrite.rotp_twoh.op.rotp_twoh." + path);
    }

    static String trim(double v) {
        if (v == Math.rint(v)) {
            return Long.toString((long) v);
        }
        return String.format(Locale.ROOT, "%.1f", v);
    }
}
