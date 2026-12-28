package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.Portraits;
import rotp.addons.twoh.client.overwrite.page.FitAudit;
import rotp.addons.twoh.client.overwrite.page.PageDraw;
import rotp.addons.twoh.client.overwrite.page.PageText;
import rotp.addons.twoh.client.overwrite.page.PaperScroll;
import rotp.addons.twoh.client.overwrite.page.StandIcons;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;

/**
 * The Truth Page's primitives for the time-flow tab, in the page's Over Heaven window (R775): the theme's colours
 * taken from the page each frame ({@link #use}), text in them, and the page's own kit controls (vanilla buttons and
 * tick boxes, gold-rimmed choices, folds, chosen rows, the kit's list bar) through {@link PageDraw}.
 */
final class TimeFlowDraw {
    static int INK = PaperKit.INK;
    static int INK_SOFT = PaperKit.INK_SOFT;
    static int INK_FAINT = PaperKit.INK_FAINT;
    static int LINE_SOFT = PaperKit.LINE_SOFT;
    static int ERROR = PaperKit.ERROR;
    static int PENDING = PaperKit.PENDING;
    private static boolean shadow;
    static final int BOX = 11;
    static final int POINTER_ROOM = 5;

    static final ResourceLocation OTHER = sprite("overwrite/dead/other");

    private TimeFlowDraw() {}

    /** The page's colours for this frame, before anything of the tab is drawn. */
    static void use() {
        PageDraw.Look look = PageDraw.look();
        INK = look.ink();
        INK_SOFT = look.inkSoft();
        INK_FAINT = look.inkFaint();
        LINE_SOFT = look.lineSoft();
        ERROR = look.error();
        PENDING = look.pending();
        shadow = look.shadow();
    }

    static ResourceLocation sprite(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }

    // ---------------------------------------------------------------------------------------------- text
    static void text(GuiGraphics g, Component text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, shadow);
    }

    static void text(GuiGraphics g, String text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, shadow);
    }

    static void text(GuiGraphics g, FormattedCharSequence text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, shadow);
    }

    static int width(Component text) {
        return font().width(text);
    }

    /** The width of what {@link #bold} draws. */
    static int boldWidth(Component text) {
        return width(text.copy().withStyle(ChatFormatting.BOLD));
    }

    static FormattedCharSequence fit(Component text, int maxWidth) {
        Font font = font();
        int width = font.width(text);
        if (width <= maxWidth) {
            return text.getVisualOrderText();
        }
        FitAudit.cut(text, width, maxWidth);
        FormattedText dots = FormattedText.of("...");
        FormattedText cut = font.substrByWidth(text, Math.max(0, maxWidth - font.width(dots)));
        return Language.getInstance().getVisualOrder(FormattedText.composite(cut, dots));
    }

    static void fitText(GuiGraphics g, Component text, int x, int y, int maxWidth, int colour) {
        g.drawString(font(), fit(text, maxWidth), x, y, colour, shadow);
    }

    static void bold(GuiGraphics g, Component text, int x, int y, int maxWidth, int colour) {
        fitText(g, text.copy().withStyle(ChatFormatting.BOLD), x, y, maxWidth, colour);
    }

    static void textRight(GuiGraphics g, Component text, int right, int y, int colour) {
        g.drawString(font(), text, right - font().width(text), y, colour, shadow);
    }

    /** Wrapped text; lines past {@code bottom} are left out. Returns the height it took. */
    static int wrap(GuiGraphics g, Component text, int x, int y, int width, int colour, int bottom) {
        List<FormattedCharSequence> lines = PageText.split(text, width);
        int drawn = 0;
        for (FormattedCharSequence line : lines) {
            if (y + drawn * 10 + 9 > bottom) {
                break;
            }
            g.drawString(font(), line, x, y + drawn * 10, colour, shadow);
            drawn++;
        }
        return drawn * 10;
    }

    /** Whether {@link #twoLines} shows the whole text. */
    static boolean fitsTwoLines(Component text, int width) {
        return font().getSplitter().splitLines(text, width, Style.EMPTY).size() <= 2;
    }

    /**
     * A list row's name on up to two lines (the 640 x 400 rule: a row is wrapped, not cut): the first line at {@code y},
     * the second ten below; past two lines the second line keeps the rest cut with dots, which the fit audit reports.
     */
    static void twoLines(GuiGraphics g, Component text, int x, int y, int width, int colour) {
        List<FormattedText> lines = font().getSplitter().splitLines(text, width, Style.EMPTY);
        if (lines.isEmpty()) {
            return;
        }
        g.drawString(font(), Language.getInstance().getVisualOrder(lines.get(0)), x, y, colour, shadow);
        if (lines.size() == 2) {
            g.drawString(font(), Language.getInstance().getVisualOrder(lines.get(1)), x, y + 10, colour, shadow);
        }
        else if (lines.size() > 2) {
            String first = lines.get(0).getString();
            String all = text.getString();
            String rest = all.startsWith(first) ? all.substring(first.length()).stripLeading()
                    : lines.get(1).getString();
            fitText(g, Component.literal(rest), x, y + 10, width, colour);
        }
    }

    // ---------------------------------------------------------------------------------------------- controls
    static void button(GuiGraphics g, Component label, int x, int y, int w, int h, boolean active, boolean hovered) {
        PageDraw.button(g, label, x, y, w, h, active, hovered, null);
    }

    static int buttonWidth(Component label) {
        return width(label) + 12;
    }

    /** A choice: vanilla's button; while on, the theme's gold rim and a line under its word. */
    static void filter(GuiGraphics g, Component label, int x, int y, int w, int h, boolean on, boolean hovered) {
        PageDraw.filter(g, label, x, y, w, h, on, hovered, false);
    }

    /** A choice that cannot be taken: vanilla's greyed button, the lock and the word. */
    static void lockedChoice(GuiGraphics g, Component label, int x, int y, int w, int h) {
        PageDraw.lockedChoice(g, label, x, y, w, h);
    }

    static void tickBox(GuiGraphics g, int x, int y, boolean on, boolean hovered) {
        PageDraw.tickBox(g, x, y, on, hovered);
    }

    static void cross(GuiGraphics g, int x, int y, boolean hovered) {
        PageDraw.cross(g, x, y, hovered);
    }

    /** A fold: the chevron, the name in the heading's gold, the count after it, a dotted rule to the end. */
    static void fold(GuiGraphics g, int x, int y, int w, Component label, int count) {
        PageDraw.fold(g, x, y, w, label, count, true);
    }

    /** A section's head; a closed one shows the right chevron (the page's folded group). */
    static void fold(GuiGraphics g, int x, int y, int w, Component label, int count, boolean open) {
        PageDraw.fold(g, x, y, w, label, count, open);
    }

    static void rowBack(GuiGraphics g, int x, int y, int w, int h, boolean chosen, boolean hovered) {
        PageDraw.rowBack(g, x, y, w, h, chosen, hovered);
    }

    /** A note: its glyph and its words beside, a line every 10, no panel. Returns its height. */
    static int band(GuiGraphics g, int x, int y, int w, Component text, PaperKit.Glyph glyph, int glyphColour,
            int textColour) {
        List<FormattedCharSequence> lines = font().split(text, w - 14);
        PaperKit.glyph(g, glyph, x, y, glyphColour);
        int ty = y + 1;
        for (FormattedCharSequence line : lines) {
            text(g, line, x + 12, ty, textColour);
            ty += 10;
        }
        return lines.size() * 10 + 2;
    }

    static int bandHeight(Component text, int w) {
        return font().split(text, w - 14).size() * 10 + 2;
    }

    static void slider(GuiGraphics g, int x, int y, int w, int h, double frac, String label, boolean hot) {
        PageDraw.slider(g, x, y, w, h, frac, label, hot);
    }

    // ---------------------------------------------------------------------------------------------- lists
    static void scrollbar(GuiGraphics g, PaperScroll s, int x, int top, int bottom, boolean hot) {
        PageDraw.scrollbar(g, s, x, top, bottom, hot);
    }

    static void shadows(GuiGraphics g, PaperScroll s, int x, int w, int top, int bottom) {
        PageDraw.shadows(g, s, x, w, top, bottom);
    }

    // ---------------------------------------------------------------------------------------------- icons
    /** A kind's icon, 16 x 16: a player's face, else the creature itself ({@link Portraits}), else the page's glyph. */
    static void kindIcon(GuiGraphics g, ResourceLocation type, int x, int y) {
        EntityType<?> entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(type).orElse(null);
        if (entityType == EntityType.PLAYER) {
            PlayerFaceRenderer.draw(g, DefaultPlayerSkin.get(new UUID(0L, 0L)), x, y, 16);
            return;
        }
        if (entityType != null && Portraits.drawn(false, SpawnEggItem.byId(entityType) != null,
                OwState.isCreature(entityType))) {
            LifeformPortrait.render(g, null, type, x, y, 16, false, 1.0F);
        }
        else {
            RenderSystem.enableBlend();
            g.blitSprite(OTHER, x + 4, y + 4, 7, 7);
            RenderSystem.disableBlend();
        }
    }

    /**
     * A being's icon, 16 x 16: a player's own face when the client knows his skin, a Stand's own head, else its kind's.
     */
    static void beingIcon(GuiGraphics g, @Nullable PlayerSkin skin, @Nullable ResourceLocation stand, ResourceLocation type,
            int x, int y) {
        if (skin != null) {
            PlayerFaceRenderer.draw(g, skin, x, y, 16);
        }
        else if (stand != null && StandIcons.draw(g, stand, x, y, 16)) {
            return;
        }
        else {
            kindIcon(g, type, x, y);
        }
    }
}
