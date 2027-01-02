package rotp.addons.twoh.client.overwrite.race;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.race.RaceModel.Details;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Field;
import rotp.addons.twoh.overwrite.race.RaceHeld;
import rotp.addons.twoh.overwrite.race.RaceRule;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What the race group offers a target and the steps of its sliders; pure, so the page's rules can be checked off the
 * game. A section is shown only when it has something to show: training when a power it holds reports a value, a change of
 * race when it holds a power or the server lists another race, weaknesses, Stands, restores of the reader's own writes;
 * the trainings kept aside only on the reader himself (the server lists them for no one else).
 */
public final class RaceChoices {
    /** The group's sections, in the page's order. */
    public enum Section {
        TRAINING, RACE, WEAKNESS, STAND, RESTORE, ARCHIVE;

        public Component label() {
            return Component.translatable("gui.rotp_twoh.race.section." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** A slider over a field: its ends and step (Stand experience in hundreds, from 0 to 10,000 past what it has). */
    public record Range(double min, double max, double step) {
        public double frac(double v) {
            return max > min ? Math.max(0, Math.min(1, (v - min) / (max - min))) : 0;
        }

        public double at(double frac) {
            double f = Math.max(0, Math.min(1, frac));
            double v = min + Math.round(f * (max - min) / step) * step;
            return Math.max(min, Math.min(max, v));
        }

        public double step(double v, int delta) {
            return Math.max(min, Math.min(max, at(frac(v)) + delta * step));
        }
    }

    /** The experience a slider reaches past what the Stand has. */
    public static final int XP_SPAN = 10_000;

    private RaceChoices() {}

    /** A row of the race section: a power it holds, to be taken by itself, or a race it could become. */
    public record Choice(ResourceLocation power, boolean taken) {}

    /** The race section's rows: every power it holds, then what it could become. */
    public static List<Choice> races(Details d) {
        List<Choice> out = new ArrayList<>();
        d.held().forEach(power -> out.add(new Choice(power, true)));
        d.destinations().stream().filter(r -> !r.equals(d.current())).forEach(r -> out.add(new Choice(r, false)));
        return out;
    }

    /** Which of the powers it holds go for a choice. */
    public static List<ResourceLocation> going(Details d, Choice c) {
        return c.taken() ? List.of(c.power()) : RaceRule.outgoing(new RaceHeld(d.held(), null), coming(c));
    }

    /** All it holds once a choice is written, empty for a human who has learned nothing. */
    public static List<ResourceLocation> after(Details d, Choice c) {
        return RaceRule.after(d.held(), going(d, c), coming(c), d.along());
    }

    @Nullable
    private static ResourceLocation coming(Choice c) {
        return c.taken() || RaceModel.HUMAN.equals(c.power()) ? null : c.power();
    }

    public static List<Section> sections(Details d, boolean self) {
        List<Section> out = new ArrayList<>();
        if (!d.trained().isEmpty()) {
            out.add(Section.TRAINING);
        }
        if (!races(d).isEmpty()) {
            out.add(Section.RACE);
        }
        if (!d.weaknesses().isEmpty()) {
            out.add(Section.WEAKNESS);
        }
        if (!d.stands().isEmpty()) {
            out.add(Section.STAND);
        }
        if (!d.restores().isEmpty()) {
            out.add(Section.RESTORE);
        }
        if (self) {
            out.add(Section.ARCHIVE);
        }
        return out;
    }

    /** The slider of a field; {@code now} is the value it has (Stand experience reaches XP_SPAN past it). */
    public static Range range(Field field, double now) {
        return switch (field) {
            case XP -> new Range(0, Math.max(0, Math.floor(now)) + XP_SPAN, 100);
            case BREATHING -> new Range(field.min, field.max, 0.5);
            default -> new Range(field.min, field.max, 1);
        };
    }
}
