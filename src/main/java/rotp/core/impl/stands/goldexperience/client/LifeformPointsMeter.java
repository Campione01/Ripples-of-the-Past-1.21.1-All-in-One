package rotp.core.impl.stands.goldexperience.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The words of the life points: "Life points 3 / 12" over the Hamon window's long bar in the picker and the lifeform menu
 * (their renderTopLine), what hovering it lists, and "2 points" beside a creature.
 */
public final class LifeformPointsMeter {
    public static final String TEXT = "jojo_ripples.lifeform_points.";
    /** Records the meter's tooltip lists one by one; the rest are counted. */
    public static final int TOOLTIP_RECORDS = 8;

    private LifeformPointsMeter() {}

    public static Component label() {
        return Component.translatable(TEXT + "label");
    }

    public static Component amount(LifeformBudgetView view) {
        return Component.translatable(TEXT + "amount", view.used(), view.cap());
    }

    /** "12 points", "1 point". */
    public static MutableComponent points(int points) {
        return Component.translatable(TEXT + (points == 1 ? "points.one" : "points"), points);
    }

    /** A creature's tooltip line for how it stands; over the cap, the meter's own line. */
    public static MutableComponent statusTooltip(LifeformBudgetView view, LifeformBudgetView.Fit fit, int points) {
        String key = TEXT + "status." + fit.name().toLowerCase(Locale.ROOT) + ".tooltip";
        return switch (fit) {
            case FITS -> Component.translatable(key, view.left() - points);
            case WAITS -> Component.translatable(key, points, view.left());
            case TOO_BIG -> Component.translatable(key, view.cap());
            case OVER -> Component.translatable(TEXT + "tooltip.over", view.used(), view.cap());
            case HUMANOID -> Component.translatable(key);
        };
    }

    /**
     * Hovering the meter: the points held of the cap, then every record holding some, the one freed soonest first, with
     * the time it has left counted on by the client (nothing when none holds any); then how points are freed.
     */
    public static List<Component> tooltip(LifeformBudgetView view, long now) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(TEXT + "tooltip.title", view.used(), view.cap()).withStyle(ChatFormatting.BOLD));
        if (view.over()) {
            lines.add(Component.translatable(TEXT + "tooltip.over", view.used(), view.cap()).withColor(PaperKit.ERROR & 0xFFFFFF));
        }
        List<LifeformBudgetView.Held> held = soonestFirst(view.held(), view.heardAt(), now);
        if (!held.isEmpty()) {
            lines.add(Component.translatable(TEXT + "tooltip.held"));
            for (LifeformBudgetView.Held record : held.subList(0, Math.min(TOOLTIP_RECORDS, held.size()))) {
                String left = GoldExperienceLifeformText.age(record.ticksLeftAt(view.heardAt(), now));
                lines.add(Component.literal(IconSymbols.TIME + " ").append(Component.translatable(
                        TEXT + (record.geneCopy() ? "tooltip.gene_copy" : "tooltip.counting"),
                        record.name(), points(record.points()), left)));
            }
            if (held.size() > TOOLTIP_RECORDS) {
                lines.add(Component.translatable(TEXT + "tooltip.more", held.size() - TOOLTIP_RECORDS));
            }
        }
        lines.add(Component.translatable(TEXT + "tooltip.release"));
        return lines;
    }

    /** The records by the time they have left {@code now}, fewest first; equal ones by name. */
    public static List<LifeformBudgetView.Held> soonestFirst(List<LifeformBudgetView.Held> held, long heardAt, long now) {
        List<LifeformBudgetView.Held> sorted = new ArrayList<>(held);
        sorted.sort(Comparator.<LifeformBudgetView.Held>comparingLong(record -> record.ticksLeftAt(heardAt, now))
                .thenComparing(LifeformBudgetView.Held::name));
        return sorted;
    }
}
