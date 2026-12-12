package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.client.overwrite.Portraits;
import rotp.addons.twoh.client.overwrite.page.FitAudit;
import rotp.addons.twoh.client.overwrite.page.PageText;
import rotp.addons.twoh.client.overwrite.page.PaperScroll;
import rotp.addons.twoh.client.overwrite.page.StandIcons;
import rotp.core.client.ui.screen_jojomenu.PaperButton;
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
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.SpawnEggItem;

/**
 * The Truth Page's paper primitives for the time-flow tab, the same pixels as the page's own PageDraw (package-private
 * there, so mirrored here; keep the two in step): ink text without shadow, paper buttons, choices framed in ink with
 * their corners left out, dotted hover lines, tick boxes, folds, sliders, notes, the paper list bar and its shadows.
 */
final class TimeFlowDraw {
    static final int INK = PaperKit.INK;
    static final int INK_SOFT = PaperKit.INK_SOFT;
    static final int INK_FAINT = PaperKit.INK_FAINT;
    static final int LINE = PaperKit.LINE;
    static final int LINE_SOFT = PaperKit.LINE_SOFT;
    static final int PANEL = PaperKit.PANEL;
    static final int PAPER_LIGHT = PaperKit.PAPER_LIGHT;
    static final int ERROR = PaperKit.ERROR;
    static final int PENDING = PaperKit.PENDING;
    static final int BOX = 11;
    static final int POINTER_ROOM = 5;

    static final ResourceLocation INSCRIBE = sprite("overwrite/action/inscribe");
    static final ResourceLocation OTHER = sprite("overwrite/dead/other");
    private static final ResourceLocation CROSS = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "widget/cross8");
    private static final ResourceLocation CROSS_HOVER =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "widget/cross8_highlighted");
    private static final ResourceLocation SHADOW_TOP =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/paper_style/empty_scroll1.png");
    private static final ResourceLocation SHADOW_BOTTOM =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/paper_style/empty_scroll2.png");

    private TimeFlowDraw() {}

    static ResourceLocation sprite(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }

    // ---------------------------------------------------------------------------------------------- text
    static void text(GuiGraphics g, Component text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, false);
    }

    static void text(GuiGraphics g, String text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, false);
    }

    static void text(GuiGraphics g, FormattedCharSequence text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, false);
    }

    static int width(Component text) {
        return font().width(text);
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
        g.drawString(font(), fit(text, maxWidth), x, y, colour, false);
    }

    static void bold(GuiGraphics g, Component text, int x, int y, int maxWidth, int colour) {
        fitText(g, text.copy().withStyle(ChatFormatting.BOLD), x, y, maxWidth, colour);
    }

    static void name(GuiGraphics g, Component text, int x, int y, int maxWidth, boolean chosen, int colour) {
        if (chosen) {
            bold(g, text, x, y, maxWidth, INK);
        }
        else {
            fitText(g, text, x, y, maxWidth, colour);
        }
    }

    static void textRight(GuiGraphics g, Component text, int right, int y, int colour) {
        g.drawString(font(), text, right - font().width(text), y, colour, false);
    }

    /** Wrapped text; lines past {@code bottom} are left out. Returns the height it took. */
    static int wrap(GuiGraphics g, Component text, int x, int y, int width, int colour, int bottom) {
        List<FormattedCharSequence> lines = PageText.split(text, width);
        int drawn = 0;
        for (FormattedCharSequence line : lines) {
            if (y + drawn * 10 + 9 > bottom) {
                break;
            }
            g.drawString(font(), line, x, y + drawn * 10, colour, false);
            drawn++;
        }
        return drawn * 10;
    }

    static int wrapHeight(Component text, int width) {
        return PageText.split(text, width).size() * 10;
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
        g.drawString(font(), Language.getInstance().getVisualOrder(lines.get(0)), x, y, colour, false);
        if (lines.size() == 2) {
            g.drawString(font(), Language.getInstance().getVisualOrder(lines.get(1)), x, y + 10, colour, false);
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
        RenderSystem.enableBlend();
        if (active) {
            g.blitSprite(PaperButton.ENABLED, x, y, w, h);
            if (hovered) {
                g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL);
            }
        }
        else {
            notch(g, x, y, w, h, LINE_SOFT);
        }
        int tw = width(label);
        int left = x + 2;
        int tx = Math.max(left, left + (w - 4 - tw) / 2);
        fitText(g, label, tx, y + (h - 8) / 2, x + w - 2 - tx, active ? INK : INK_FAINT);
        RenderSystem.disableBlend();
    }

    static int buttonWidth(Component label) {
        return width(label) + 12;
    }

    static void notch(GuiGraphics g, int x, int y, int w, int h, int colour) {
        g.fill(x + 1, y, x + w - 1, y + 1, colour);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, colour);
        g.fill(x, y + 1, x + 1, y + h - 1, colour);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, colour);
    }

    static void pointer(GuiGraphics g, int x, int y, int colour) {
        for (int i = 0; i < 3; i++) {
            g.fill(x + i, y + i, x + i + 1, y + 5 - i, colour);
        }
    }

    static void dotted(GuiGraphics g, int x0, int x1, int y, int colour) {
        for (int i = x0; i < x1; i += 2) {
            g.fill(i, y, i + 1, y + 1, colour);
        }
    }

    /** A choice: the paper button; while on, an ink frame and a line under its word. */
    static void filter(GuiGraphics g, Component label, int x, int y, int w, int h, boolean on, boolean hovered) {
        RenderSystem.enableBlend();
        g.blitSprite(PaperButton.ENABLED, x, y, w, h);
        if (hovered && !on) {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL);
        }
        RenderSystem.disableBlend();
        if (on) {
            notch(g, x, y, w, h, INK);
        }
        int tw = width(label);
        int tx = x + (w - tw) / 2;
        int ty = y + (h - 8) / 2;
        text(g, label, tx, ty, on ? INK : INK_SOFT);
        if (on && tw > 0) {
            g.fill(tx, ty + 9, tx + tw, ty + 10, INK);
        }
    }

    /** A choice that cannot be taken: its outline, the lock and the word in faint ink. */
    static void lockedChoice(GuiGraphics g, Component label, int x, int y, int w, int h) {
        notch(g, x, y, w, h, LINE_SOFT);
        PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + 2, y + (h - 9) / 2, INK_FAINT);
        text(g, label, x + 12, y + (h - 8) / 2, INK_FAINT);
    }

    static void tickBox(GuiGraphics g, int x, int y, boolean on, boolean hovered) {
        notch(g, x, y, BOX, BOX, hovered ? INK : INK_SOFT);
        if (on) {
            PaperKit.glyph(g, PaperKit.Glyph.CHECK, x + 1, y + 1, INK);
        }
    }

    static void cross(GuiGraphics g, int x, int y, boolean hovered) {
        RenderSystem.enableBlend();
        g.blitSprite(hovered ? CROSS_HOVER : CROSS, x, y, 8, 8);
        RenderSystem.disableBlend();
    }

    /** A fold: the chevron, the name in ink, the count after it in soft ink, a dotted rule to the end. */
    static void fold(GuiGraphics g, int x, int y, int w, Component label, int count) {
        fold(g, x, y, w, label, count, true);
    }

    /** A section's head; a closed one shows the right chevron (the page's folded group). */
    static void fold(GuiGraphics g, int x, int y, int w, Component label, int count, boolean open) {
        PaperKit.glyph(g, open ? PaperKit.Glyph.CHEVRON_DOWN : PaperKit.Glyph.CHEVRON_RIGHT, x, y, INK_SOFT);
        int tx = x + 11;
        text(g, label, tx, y + 1, INK);
        int lx = tx + width(label) + 4;
        if (count >= 0) {
            String c = Integer.toString(count);
            text(g, c, lx, y + 1, INK_SOFT);
            lx += font().width(c) + 4;
        }
        if (lx < x + w) {
            dotted(g, lx, x + w, y + 5, LINE_SOFT);
        }
    }

    static void rowBack(GuiGraphics g, int x, int y, int w, int h, boolean chosen, boolean hovered) {
        if (chosen) {
            notch(g, x, y, w, h, INK_SOFT);
            pointer(g, x - 3, y + h / 2 - 2, INK);
        }
        else if (hovered) {
            dotted(g, x + 1, x + w - 1, y + h - 1, LINE);
        }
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
        notch(g, x, y, w, h, hot ? INK_SOFT : LINE);
        int handle = x + 1 + (int) (Math.max(0, Math.min(1, frac)) * (w - 4));
        dotted(g, x + 2, handle, y + h - 3, LINE);
        g.fill(handle, y + 1, handle + 2, y + h - 1, INK);
        text(g, label, sliderLabelX(x, w, handle, font().width(label)), y + (h - 8) / 2, INK);
    }

    static int sliderLabelX(int x, int w, int handle, int labelW) {
        int centred = x + (w - labelW) / 2;
        if (handle + 2 + 1 < centred || handle - 1 > centred + labelW) {
            return centred;
        }
        int left = handle - 3 - labelW;
        int right = handle + 2 + 3;
        boolean leftFits = left >= x + 2;
        boolean rightFits = right + labelW <= x + w - 2;
        if (leftFits && (!rightFits || handle - x > x + w - handle)) {
            return left;
        }
        return rightFits ? right : centred;
    }

    // ---------------------------------------------------------------------------------------------- lists
    static void scrollbar(GuiGraphics g, PaperScroll s, int x, int top, int bottom, boolean hot) {
        if (!s.scrolls()) {
            return;
        }
        g.fill(x, top, x + PaperScroll.BAR_W, bottom, PANEL);
        int ty = s.thumbTop();
        g.fill(x, ty, x + PaperScroll.BAR_W, ty + s.thumbHeight(), hot || s.dragging() ? INK_SOFT : LINE);
    }

    static void shadows(GuiGraphics g, PaperScroll s, int x, int w, int top, int bottom) {
        RenderSystem.enableBlend();
        if (s.cutAbove()) {
            g.blit(SHADOW_TOP, x, top, w, 9, 0F, 0F, 230, 9, 256, 256);
        }
        if (s.cutBelow()) {
            g.blit(SHADOW_BOTTOM, x, bottom - 9, w, 9, 0F, 0F, 230, 9, 256, 256);
        }
        RenderSystem.disableBlend();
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
                entityType.getCategory() != MobCategory.MISC)) {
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
