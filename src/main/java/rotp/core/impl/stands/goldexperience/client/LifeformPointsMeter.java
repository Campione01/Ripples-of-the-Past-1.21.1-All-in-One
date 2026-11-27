package rotp.core.impl.stands.goldexperience.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.hud_power.BarSlices;
import rotp.core.client.ui.hud_power.Bars;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import rotp.core.config.client.screen.PaperKit;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The life points meter of the picker, the lifeform menu and the follower panel: the HUD's mini bar in the Stand's own
 * colour, as the Hamon, vampire and Pillar Man bars are, with "Life points" before it and "3 / 12" after it.
 */
public final class LifeformPointsMeter {
    public static final String TEXT = "jojo_ripples.lifeform_points.";
    public static final int LENGTH = 72;
    public static final int HEIGHT = Bars.HORIZONTAL_WIDTH_MINI;
    public static final int GAP = 4;
    /** Records the meter's tooltip lists one by one; the rest are counted. */
    public static final int TOOLTIP_RECORDS = 8;
    // the mini bar's frame is hollow (on the HUD the world shows through); on paper its own edge colour fills it
    static final int TRACK = 0xFF2D2D2D;
    static final int MARK_ON_FILL = 0x80000000;
    static final int MARK_EMPTY = 0xFF4A4A4A;
    // Gold Experience's skin colour (stand_skins/gold_experience/skin.json)
    static final int GOLD_EXPERIENCE_RGB = 0xD88F1F;

    private LifeformPointsMeter() {}

    /** The colour of the user's Stand (its skin's, as the HUD's bars), Gold Experience's own when there is none. */
    public static int standRgb() {
        StandSkin skin = StandSkinsLoader.getInstance() != null ? StandSkinsLoader.getCurSkin() : null;
        return skin != null ? skin.getColor() & 0xFFFFFF : GOLD_EXPERIENCE_RGB;
    }

    /** Where the meter's parts go when it ends at {@code right}: label, bar, amount; a meter without its label starts at the bar. */
    public record Layout(int labelX, int barX, int amountX, int left) {}

    public static Layout layout(int right, int labelWidth, int amountWidth, int length, boolean withLabel) {
        int amountX = right - amountWidth;
        int barX = amountX - GAP - length;
        int labelX = withLabel ? barX - GAP - labelWidth : barX;
        return new Layout(labelX, barX, amountX, labelX);
    }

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

    /** The words beside the chosen one: "Fits", "Does not fit, 9 left", "Over the cap of 8", "Over the cap", "Requiem only". */
    public static MutableComponent status(LifeformBudgetView view, LifeformBudgetView.Fit fit) {
        String key = TEXT + "status." + fit.name().toLowerCase(Locale.ROOT);
        return switch (fit) {
            case WAITS -> Component.translatable(key, view.left());
            case TOO_BIG -> Component.translatable(key, view.cap());
            case FITS, OVER, HUMANOID -> Component.translatable(key);
        };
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

    /** The whole meter ending at {@code right}, its bar's top at {@code barY} (the words sit on the bar's line); its layout. */
    public static Layout render(GuiGraphics graphics, Font font, int right, int barY, LifeformBudgetView view,
            int chosen, LifeformBudgetView.Fit fit, int standRgb, boolean withLabel) {
        Component amount = amount(view);
        Component label = label();
        Layout layout = layout(right, font.width(label), font.width(amount), LENGTH, withLabel);
        // a digit is 7 pixels high: centred on the bar
        int textY = barY + (HEIGHT - 7) / 2;
        if (withLabel) {
            graphics.drawString(font, label, layout.labelX(), textY, PaperKit.INK_SOFT, false);
        }
        renderBar(graphics, layout.barX(), barY, LENGTH, view.meter(chosen, fit), view.cap(), standRgb);
        graphics.drawString(font, amount, layout.amountX(), textY, view.over() ? PaperKit.ERROR : PaperKit.INK, false);
        return layout;
    }

    /** The bar alone: the track, the held points solid, the chosen ones at 40%, and a mark per point (per ten). */
    public static void renderBar(GuiGraphics graphics, int x, int y, int length, LifeformBudgetView.Meter meter, int cap,
            int standRgb) {
        graphics.fill(x + 1, y + 1, x + length - 1, y + HEIGHT - 1, TRACK);
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        Bars.renderHorizontalMiniFrame(graphics.pose(), x, y, length, 1.0F);
        float filled;
        if (meter.allRed()) {
            Bars.renderHorizontalMiniFill(graphics.pose(), x, y, length, 0, 1, ARGB.color(1.0F, PaperKit.ERROR));
            filled = 1;
        }
        else {
            if (meter.hasPending()) {
                Bars.renderHorizontalMiniFill(graphics.pose(), x, y, length, meter.pendingFrom(), meter.pendingTo(),
                        ARGB.color(0.4F, meter.pendingRed() ? PaperKit.ERROR : standRgb));
            }
            Bars.renderHorizontalMiniFill(graphics.pose(), x, y, length, 0, meter.solid(), ARGB.color(1.0F, standRgb));
            filled = Math.max(meter.solid(), meter.pendingTo());
        }
        float fillEnd = BarSlices.fillEnd(length, filled);
        for (int point : LifeformBudgetView.ticks(cap)) {
            int column = LifeformBudgetView.tickColumn(length, point, cap);
            graphics.fill(x + column, y + 1, x + column + 1, y + HEIGHT - 1, column + 0.5F < fillEnd ? MARK_ON_FILL : MARK_EMPTY);
        }
    }

    /**
     * Hovering the meter: the points held of the cap, then every record holding some, the one freed soonest first, with
     * the time it has left counted on by the client; then how points are freed.
     */
    public static List<Component> tooltip(LifeformBudgetView view, long now) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(TEXT + "tooltip.title", view.used(), view.cap()).withStyle(ChatFormatting.BOLD));
        if (view.over()) {
            lines.add(Component.translatable(TEXT + "tooltip.over", view.used(), view.cap()).withColor(PaperKit.ERROR & 0xFFFFFF));
        }
        List<LifeformBudgetView.Held> held = soonestFirst(view.held(), view.heardAt(), now);
        if (held.isEmpty()) {
            lines.add(Component.translatable(TEXT + "tooltip.none"));
        }
        else {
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
