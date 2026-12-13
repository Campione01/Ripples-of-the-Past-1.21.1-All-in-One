package rotp.core.impl.stands.goldexperience.client;

import rotp.core.client.ui.utils.CjkText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

/**
 * The paper tooltips of Choose Lifeform and the lifeform menu, with the core's icon symbols in their lines. The symbols
 * take the colour their own run of text gives them: the size's light grey cube the line's ink (it would vanish on the
 * paper), the heart and the sword white, so as they are.
 */
public final class LifeformTooltip {
    private static final int AS_DRAWN = 0xFFFFFF;

    private LifeformTooltip() {}

    /** A symbol drawn as it is. */
    public static MutableComponent icon(char symbol) {
        return Component.literal(String.valueOf(symbol)).withColor(AS_DRAWN);
    }

    /** A symbol drawn in this colour. */
    public static MutableComponent icon(char symbol, int color) {
        return Component.literal(String.valueOf(symbol)).withColor(color & 0xFFFFFF);
    }

    /** "1.4", "30", "0.6": one decimal at most, none for a whole number. */
    public static String number(float value) {
        float tenths = Math.round(value * 10F) / 10F;
        return tenths == Math.rint(tenths) ? Integer.toString(Math.round(tenths)) : String.format(Locale.ROOT, "%.1f", tenths);
    }

    /**
     * The size, health and attack line: "[cube]1.4x1.6  [heart]30  [sword]0"; a weakened copy's health and attack as
     * "60 -> 30".
     */
    public static MutableComponent factsLine(LifeformBudgetData.KindFacts facts, LifeformBudgetData.Weakening weakening,
            int color) {
        MutableComponent line = Component.empty().withColor(color & 0xFFFFFF);
        line.append(icon(IconSymbols.VOLUME, color)).append(number(facts.width()) + "×" + number(facts.height()) + "  ");
        line.append(icon(IconSymbols.HEALTH)).append(weakened(facts.health(), weakening.health()) + "  ");
        line.append(icon(IconSymbols.DAMAGE)).append(weakened(facts.attack(), weakening.attack()));
        return line;
    }

    static String weakened(float value, float kept) {
        return kept < 1F ? number(value) + " → " + number(value * kept) : number(value);
    }

    /** Draws the lines on the paper tooltip, each split to {@code wrap}, at once (the symbols' colours need it so). */
    public static void render(GuiGraphics graphics, Font font, List<Component> lines, int wrap,
            ClientTooltipPositioner positioner, int mouseX, int mouseY) {
        List<FormattedCharSequence> split = new ArrayList<>();
        for (Component line : lines) {
            split.addAll(CjkText.split(font, line, wrap));
        }
        TooltipParams.set(TooltipParams.paperStyle(1));
        boolean recolor = IconSymbols.canRecolor;
        IconSymbols.canRecolor = true;
        try {
            graphics.renderTooltip(font, split, positioner, mouseX, mouseY);
        }
        finally {
            IconSymbols.canRecolor = recolor;
        }
    }

    /** {@link #render} in vanilla's dark tooltip, as the Hamon window's screens show theirs. */
    public static void renderVanilla(GuiGraphics graphics, Font font, List<Component> lines, int wrap,
            ClientTooltipPositioner positioner, int mouseX, int mouseY) {
        List<FormattedCharSequence> split = new ArrayList<>();
        for (Component line : lines) {
            split.addAll(CjkText.split(font, line, wrap));
        }
        boolean recolor = IconSymbols.canRecolor;
        IconSymbols.canRecolor = true;
        try {
            graphics.renderTooltip(font, split, positioner, mouseX, mouseY);
        }
        finally {
            IconSymbols.canRecolor = recolor;
        }
    }

    /** A line in a colour of the paper (ink by default). */
    public static MutableComponent line(Component text, int color) {
        return text.copy().withColor(color & 0xFFFFFF);
    }

    public static MutableComponent ink(Component text) {
        return line(text, PaperKit.INK);
    }
}
