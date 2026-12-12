package rotp.addons.twoh.client.overwrite.page;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwModel.EffectView;
import rotp.addons.twoh.client.overwrite.Portraits;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.PaperButton;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

/**
 * The Truth Page's look in the core's paper style (owner, 2026-11-26), drawn rough the way ROTP and vanilla draw on paper
 * (owner, 2026-11-27: no large solid blocks): the paper window and button sprites, PaperKit's colours and glyphs, the
 * JoJo menu's tabs on the right, a one-line header. A chosen row, tile or choice is a one-pixel ink frame with its corners
 * left out (a chosen row also gets a pointer in the margin), the row under the mouse a dotted line; tick boxes, sliders
 * and folds are ink on the paper; a note is its glyph and its words, with no panel behind. Text is the game's font
 * without shadow, in ink, as the core draws on paper. Everything is in GUI pixels.
 */
final class PageDraw {
    static final int INK = PaperKit.INK;
    static final int INK_SOFT = PaperKit.INK_SOFT;
    static final int INK_FAINT = PaperKit.INK_FAINT;
    static final int LINE = PaperKit.LINE;
    static final int LINE_SOFT = PaperKit.LINE_SOFT;
    static final int PANEL = PaperKit.PANEL;
    static final int PAPER = PaperKit.PAPER;
    static final int PAPER_LIGHT = PaperKit.PAPER_LIGHT;
    static final int ACCENT = PaperKit.ACCENT;
    static final int ACCENT_FILL = PaperKit.ACCENT_FILL;
    static final int ERROR = PaperKit.ERROR;
    static final int PENDING = PaperKit.PENDING;
    static final int HOVER = PaperKit.HOVER;
    /** A health bar's fill: the paper style's own red. */
    static final int HEALTH = PaperKit.ERROR;

    static final ResourceLocation INSCRIBE = sprite("overwrite/action/inscribe");
    static final ResourceLocation PIN = sprite("overwrite/action/pin");
    static final ResourceLocation OTHER = sprite("overwrite/dead/other");
    static final ResourceLocation STAR_ON = sprite("overwrite/page/star_on");
    static final ResourceLocation STAR_OFF = sprite("overwrite/page/star_off");
    static final ResourceLocation CROSS = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "widget/cross8");
    static final ResourceLocation CROSS_HOVER =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "widget/cross8_highlighted");
    private static final ResourceLocation SHADOW_TOP =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/paper_style/empty_scroll1.png");
    private static final ResourceLocation SHADOW_BOTTOM =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/gui/paper_style/empty_scroll2.png");
    /** The settings checklist's tick box. */
    static final int BOX = 11;
    /** How far left of a list's content a chosen row's pointer reaches: a list's clip starts this far out. */
    static final int POINTER_ROOM = 5;

    private PageDraw() {}

    static ResourceLocation sprite(String path) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, path);
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }

    // ---------------------------------------------------------------------------------------------- the window
    static void window(GuiGraphics g, PageLayout l) {
        RenderSystem.enableBlend();
        g.blitSprite(PaperKit.WINDOW, l.x(), l.y(), l.w(), l.h());
        RenderSystem.disableBlend();
    }

    /** ModConfigScreen.renderHeader without its second line: the page's name in bold, then the soft rule under it. */
    static void header(GuiGraphics g, PageLayout l, Component title) {
        Component bold = title.copy().withStyle(ChatFormatting.BOLD);
        text(g, bold, l.x() + (l.w() - width(bold)) / 2, l.y() + 7, INK);
        g.fill(l.x() + 8, l.lineY(), l.x() + l.w() - 8, l.lineY() + 1, LINE_SOFT);
        g.fill(l.divider(), l.top(), l.divider() + 1, l.bottom(), LINE_SOFT);
    }

    /** IJojoMenuScreen.renderTabs, the right column: the first tab's own sprite, the chosen one light. */
    static void tab(GuiGraphics g, PageLayout l, int index, boolean chosen) {
        int x = l.tabsX();
        int y = l.y() + index * IJojoMenuScreen.TAB_WIDTH;
        int u = IJojoMenuScreen.TAB_LENGTH * 3 + (index == 0 ? 0 : IJojoMenuScreen.TAB_LENGTH);
        int v = IJojoMenuScreen.TAB_LENGTH * 2 + (chosen ? IJojoMenuScreen.TAB_WIDTH : 0);
        RenderSystem.enableBlend();
        g.blit(IJojoMenuScreen.TABS_TEXTURE, x, y, u, v, IJojoMenuScreen.TAB_LENGTH, IJojoMenuScreen.TAB_WIDTH);
        RenderSystem.disableBlend();
    }

    static int tabAt(PageLayout l, double mouseX, double mouseY, int count) {
        if (mouseX <= l.x() + l.w() || mouseX > l.x() + l.w() + IJojoMenuScreen.TAB_LENGTH || mouseY < l.y()) {
            return -1;
        }
        int i = (int) ((mouseY - l.y()) / IJojoMenuScreen.TAB_WIDTH);
        return i < count ? i : -1;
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

    static void bold(GuiGraphics g, Component text, int x, int y, int maxWidth, int colour) {
        fitText(g, text.copy().withStyle(ChatFormatting.BOLD), x, y, maxWidth, colour);
    }

    /** A row's name: bold ink while the row is chosen, else in the colour given (ink, or faint when unusable). */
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

    static int width(Component text) {
        return font().width(text);
    }

    /** The text cut to the width with dots, as one line (PaperUi.oneLine). */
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

    /** The hover window's text room: its width less the frame and the padding on both sides. */
    static final int HOVER_TEXT_W = HoverClock.MAX_W - 2 - 2 * HoverClock.PAD;

    /**
     * The hover window (ui-text TEXT-RULES): see-through paper in a one-pixel rule, ink lines wrapped at
     * {@link #HOVER_TEXT_W}, by the pointer and above everything else on the screen.
     */
    static void hoverWindow(GuiGraphics g, List<Component> text, int mouseX, int mouseY, int screenW, int screenH,
            boolean left) {
        List<FormattedCharSequence> lines = new java.util.ArrayList<>();
        for (Component c : text) {
            lines.addAll(PageText.split(c, HOVER_TEXT_W));
        }
        if (lines.isEmpty()) {
            return;
        }
        int textW = 0;
        for (FormattedCharSequence line : lines) {
            textW = Math.max(textW, font().width(line));
        }
        int w = textW + 2 + 2 * HoverClock.PAD;
        int h = lines.size() * 10 - 1 + 2 + 2 * HoverClock.PAD;
        int[] at = HoverClock.place(mouseX, mouseY, w, h, screenW, screenH, left);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        RenderSystem.enableBlend();
        g.fill(at[0], at[1], at[0] + w, at[1] + h, (PAPER & 0xFFFFFF) | HoverClock.ALPHA << 24);
        notch(g, at[0], at[1], w, h, LINE);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font(), lines.get(i), at[0] + 1 + HoverClock.PAD, at[1] + 1 + HoverClock.PAD + i * 10, INK,
                    false);
        }
        RenderSystem.disableBlend();
        g.pose().popPose();
    }

    // ---------------------------------------------------------------------------------------------- controls
    /** ConfigControls.PaperAction: the paper sprite, PANEL under the mouse; only its frame while it cannot be used. */
    static int button(GuiGraphics g, Component label, int x, int y, int w, int h, boolean active, boolean hovered,
            @Nullable ResourceLocation icon) {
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
        int pad = 0;
        if (icon != null) {
            g.blitSprite(icon, x + 4, y + (h - 7) / 2, 7, 7);
            pad = 10;
        }
        int tw = width(label);
        int left = x + 2 + pad;
        int tx = Math.max(left, left + (w - 4 - pad - tw) / 2);
        fitText(g, label, tx, y + (h - 8) / 2, x + w - 2 - tx, active ? INK : INK_FAINT);
        RenderSystem.disableBlend();
        return w;
    }

    static int buttonWidth(Component label, boolean icon) {
        return width(label) + 12 + (icon ? 10 : 0);
    }

    /** A one-pixel frame without its four corner pixels, as vanilla draws its rough boxes. */
    static void notch(GuiGraphics g, int x, int y, int w, int h, int colour) {
        g.fill(x + 1, y, x + w - 1, y + 1, colour);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, colour);
        g.fill(x, y + 1, x + 1, y + h - 1, colour);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, colour);
    }

    /** The small ink pointer in the margin beside a chosen row: three columns, 5, 3 and 1 high. */
    static void pointer(GuiGraphics g, int x, int y, int colour) {
        for (int i = 0; i < 3; i++) {
            g.fill(x + i, y + i, x + i + 1, y + 5 - i, colour);
        }
    }

    /** Every other pixel from x0 to x1. */
    static void dotted(GuiGraphics g, int x0, int x1, int y, int colour) {
        for (int i = x0; i < x1; i += 2) {
            g.fill(i, y, i + 1, y + 1, colour);
        }
    }

    /** A choice: the paper button; while on, an ink frame and a line under its word. */
    static void filter(GuiGraphics g, Component label, int x, int y, int w, int h, boolean on, boolean hovered) {
        filter(g, label, x, y, w, h, on, hovered, false);
    }

    /** Room a locked choice keeps at its right edge for the lock glyph (7 px and a gap). */
    static final int LOCK_ROOM = 9;

    /** A choice chip's width: its word and margins, and the lock's own room when locked. */
    static int chipWidth(Component label, boolean locked) {
        return width(label) + 8 + (locked ? LOCK_ROOM : 0);
    }

    /** As above; a locked choice draws its lock in room of its own, never over the word. */
    static void filter(GuiGraphics g, Component label, int x, int y, int w, int h, boolean on, boolean hovered,
            boolean locked) {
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
        int room = locked ? LOCK_ROOM : 0;
        int tx = x + (w - room - tw) / 2;
        int ty = y + (h - 8) / 2;
        text(g, label, tx, ty, on ? INK : INK_SOFT);
        if (on && tw > 0) {
            g.fill(tx, ty + 9, tx + tw, ty + 10, INK);
        }
        if (locked) {
            PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + w - LOCK_ROOM, y + (h - 12) / 2, INK_SOFT);
        }
    }

    /** A choice with an icon instead of a word: a 9 px glyph at its own size, a larger icon at 16; framed in ink while on. */
    static void iconFilter(GuiGraphics g, ResourceLocation icon, int iconSize, int x, int y, int size, boolean on,
            boolean hovered) {
        RenderSystem.enableBlend();
        g.blitSprite(PaperButton.ENABLED, x, y, size, size);
        if (hovered && !on) {
            g.fill(x + 1, y + 1, x + size - 1, y + size - 1, PANEL);
        }
        g.blitSprite(icon, x + (size - iconSize) / 2, y + (size - iconSize) / 2, iconSize, iconSize);
        RenderSystem.disableBlend();
        if (on) {
            notch(g, x, y, size, size, INK);
        }
    }

    /** A tick box in ink on the paper: its frame, and the check when ticked. */
    static void tickBox(GuiGraphics g, int x, int y, boolean on, boolean hovered) {
        notch(g, x, y, BOX, BOX, hovered ? INK : INK_SOFT);
        if (on) {
            PaperKit.glyph(g, PaperKit.Glyph.CHECK, x + 1, y + 1, INK);
        }
    }

    static void star(GuiGraphics g, int x, int y, boolean on) {
        RenderSystem.enableBlend();
        g.blitSprite(on ? STAR_ON : STAR_OFF, x, y, 9, 9);
        RenderSystem.disableBlend();
    }

    /** The core's small cross (StandSkillsScreen), for forgetting a row or clearing the search. */
    static void cross(GuiGraphics g, int x, int y, boolean hovered) {
        RenderSystem.enableBlend();
        g.blitSprite(hovered ? CROSS_HOVER : CROSS, x, y, 8, 8);
        RenderSystem.disableBlend();
    }

    /** A fold: the chevron, the name in ink, the count after it in soft ink, a dotted rule to the end. */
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

    /** A chosen row: an ink frame with its corners out and the pointer left of it; the row under the mouse: a dotted line. */
    static void rowBack(GuiGraphics g, int x, int y, int w, int h, boolean chosen, boolean hovered) {
        if (chosen) {
            notch(g, x, y, w, h, INK_SOFT);
            pointer(g, x - 3, y + h / 2 - 2, INK);
        }
        else if (hovered) {
            dotted(g, x + 1, x + w - 1, y + h - 1, LINE);
        }
    }

    /** A tile: a soft frame, an ink one when chosen, a darker one under the mouse; nothing filled. */
    static void tile(GuiGraphics g, int x, int y, int size, boolean chosen, boolean hovered) {
        notch(g, x, y, size, size, chosen ? INK : hovered ? LINE : LINE_SOFT);
    }

    /** A note: its glyph (or a 9 px sprite) and its words beside, a line every 10, no panel. Returns its height. */
    static int band(GuiGraphics g, int x, int y, int w, Component text, @Nullable PaperKit.Glyph glyph, int glyphColour,
            @Nullable ResourceLocation icon) {
        List<FormattedCharSequence> lines = font().split(text, w - 14);
        if (icon != null) {
            RenderSystem.enableBlend();
            g.blitSprite(icon, x, y, 9, 9);
            RenderSystem.disableBlend();
        }
        else if (glyph != null) {
            PaperKit.glyph(g, glyph, x, y, glyphColour);
        }
        int ty = y + 1;
        for (FormattedCharSequence line : lines) {
            text(g, line, x + 12, ty, INK);
            ty += 10;
        }
        return lines.size() * 10 + 2;
    }

    static int bandHeight(Component text, int w) {
        return font().split(text, w - 14).size() * 10 + 2;
    }

    /** A slider in ink: its frame, a dotted track up to a 2 px handle, the value in the middle, beside the handle when
     * the handle would cross it. */
    static void slider(GuiGraphics g, int x, int y, int w, int h, double frac, String label, boolean hot) {
        notch(g, x, y, w, h, hot ? INK_SOFT : LINE);
        int handle = x + 1 + (int) (Math.max(0, Math.min(1, frac)) * (w - 4));
        dotted(g, x + 2, handle, y + h - 3, LINE);
        g.fill(handle, y + 1, handle + 2, y + h - 1, INK);
        text(g, label, sliderLabelX(x, w, handle, font().width(label)), y + (h - 8) / 2, INK);
    }

    /**
     * Where a slider's value starts: centred, or 3 px clear of the handle on the side with more room when the handle
     * would cross it there; centred after all when neither side holds it inside the frame.
     */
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

    static void health(GuiGraphics g, int x, int y, int w, float health, float max) {
        g.fill(x, y, x + w, y + 4, LINE);
        g.fill(x + 1, y + 1, x + w - 1, y + 3, PAPER_LIGHT);
        if (max > 0 && !Float.isNaN(health)) {
            int fill = (int) ((w - 2) * Math.max(0F, Math.min(1F, health / max)));
            g.fill(x + 1, y + 1, x + 1 + fill, y + 3, HEALTH);
        }
    }

    /** A kind's glyph and word, without a box: "✱ event", "∞ state", "⧖ process"; the note after it if asked. */
    static int kind(GuiGraphics g, Kind kind, int x, int y, boolean note) {
        return kind(g, kind, x, y, note ? kind.note() : null, PageLayout.KIND_LABEL_GAP);
    }

    /** The kind's glyph and name, then its note: the kind's own, or another (a state's real duration). */
    static int kind(GuiGraphics g, Kind kind, int x, int y, @javax.annotation.Nullable Component note, int labelGap) {
        RenderSystem.enableBlend();
        g.blitSprite(kind.sprite(), x, y + 1, 7, 7);
        RenderSystem.disableBlend();
        Component label = kind.label();
        int labelOffset = 7 + labelGap;
        text(g, label, x + labelOffset, y, INK_SOFT);
        int w = labelOffset + width(label);
        if (note != null) {
            Component n = Component.literal(" · ").append(note);
            text(g, n, x + w, y, INK_SOFT);
            w += width(n);
        }
        return w;
    }

    // ---------------------------------------------------------------------------------------------- lists
    /** The core's paper bar (the Stand skills page's strip over a light gutter), greyed under the mouse or dragged. */
    static void scrollbar(GuiGraphics g, PaperScroll s, int x, int top, int bottom, boolean hot) {
        if (!s.scrolls()) {
            return;
        }
        PaperKit.scrollBar(g, x, top, bottom - top, s.thumbTop(), s.thumbHeight(), hot || s.dragging());
    }

    /** The core's empty_scroll shadows where a list goes on past its top or its bottom. */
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
    /** An effect's own icon at 9 x 9. */
    static void effect(GuiGraphics g, EffectView effect, int x, int y) {
        Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT
                .getHolder(ResourceKey.create(Registries.MOB_EFFECT, effect.effect())).orElse(null);
        if (holder == null) {
            return;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getMobEffectTextures().get(holder);
        g.blit(x, y, 0, 9, 9, sprite);
    }

    /** Entities whose item has another name (pass H1-D10); any other entity tries the item of its own id. */
    private static final java.util.Map<String, String> ICON_ITEMS = java.util.Map.ofEntries(
            java.util.Map.entry("minecraft:boat", "minecraft:oak_boat"),
            java.util.Map.entry("minecraft:chest_boat", "minecraft:oak_chest_boat"),
            java.util.Map.entry("minecraft:spawner_minecart", "minecraft:minecart"),
            java.util.Map.entry("minecraft:leash_knot", "minecraft:lead"),
            java.util.Map.entry("minecraft:eye_of_ender", "minecraft:ender_eye"),
            java.util.Map.entry("minecraft:fishing_bobber", "minecraft:fishing_rod"),
            java.util.Map.entry("minecraft:fireball", "minecraft:fire_charge"),
            java.util.Map.entry("minecraft:small_fireball", "minecraft:fire_charge"),
            java.util.Map.entry("minecraft:dragon_fireball", "minecraft:dragon_breath"),
            java.util.Map.entry("minecraft:wither_skull", "minecraft:wither_skeleton_skull"),
            java.util.Map.entry("minecraft:breeze_wind_charge", "minecraft:wind_charge"),
            java.util.Map.entry("minecraft:experience_orb", "minecraft:experience_bottle"),
            java.util.Map.entry("minecraft:potion", "minecraft:splash_potion"));

    /** The id of the item that stands for an entity: a renamed one, else the entity's own id. Pure. */
    static String iconItemId(ResourceLocation type) {
        return ICON_ITEMS.getOrDefault(type.toString(), type.toString());
    }

    /** The item that stands for an entity without a spawn egg (a minecart its minecart, a boat a boat), or null. */
    @Nullable
    static Item iconItem(ResourceLocation type) {
        ResourceLocation id = ResourceLocation.tryParse(iconItemId(type));
        Item item = id != null ? BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR) : Items.AIR;
        return item == Items.AIR ? null : item;
    }

    /**
     * A creature's icon, 16 x 16: a player's face (the tracked player's skin, else the default one), else the creature
     * itself ({@link Portraits}), else the item that stands for it (a minecart, a boat: pass H1-D10), else a plain
     * glyph. A faded icon (the dead) is washed with paper.
     */
    static void typeIcon(GuiGraphics g, ResourceLocation type, int entityId, int x, int y, boolean faded) {
        typeIcon(g, type, entityId, x, y, faded, 16);
    }

    /**
     * As {@link #typeIcon(GuiGraphics, ResourceLocation, int, int, int, boolean)} at {@code size}: a creature is drawn
     * itself, as the core's Gold Experience lifeform page draws it (the marked one as this client sees it), with or
     * without a spawn egg.
     */
    static void typeIcon(GuiGraphics g, ResourceLocation type, int entityId, int x, int y, boolean faded, int size) {
        Minecraft minecraft = Minecraft.getInstance();
        EntityType<?> entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(type).orElse(null);
        Entity live = minecraft.level != null && entityId >= 0 ? minecraft.level.getEntity(entityId) : null;
        if (entityType == EntityType.PLAYER) {
            PlayerFaceRenderer.draw(g, live instanceof AbstractClientPlayer player ? player.getSkin()
                    : DefaultPlayerSkin.get(new UUID(0L, 0L)), x, y, size);
        }
        else if (entityType != null && Portraits.drawn(live instanceof LivingEntity && live.getType() == entityType,
                SpawnEggItem.byId(entityType) != null, entityType.getCategory() != MobCategory.MISC)) {
            LifeformPortrait.render(g, live != null && live.getType() == entityType ? live : null, type, x, y, size,
                    false, 1.0F);
        }
        else {
            Item stand = iconItem(type);
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(size / 16F, size / 16F, 1F);
            if (stand != null) {
                g.renderItem(new ItemStack(stand), 0, 0);
            }
            else {
                g.blitSprite(OTHER, 4, 4, 7, 7);
            }
            g.pose().popPose();
        }
        if (faded) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(x, y, x + size, y + size, 0xA0EEF0F2);
            g.pose().popPose();
        }
    }

    /** A 7 x 7 arrow in one of eight directions: 0 straight ahead, then clockwise in steps of 45 degrees. */
    static void arrow(GuiGraphics g, int x, int y, int direction, int colour) {
        String[] up = {"...X...", "..XXX..", ".X.X.X.", "...X...", "...X...", "...X...", "...X..."};
        String[] diag = {"..XXXX.", "....XX.", "...X.X.", "..X..X.", ".X.....", "X......", "......."};
        String[] base = direction % 2 == 0 ? up : diag;
        int turns = Math.floorMod(direction / 2, 4);
        for (int j = 0; j < 7; j++) {
            for (int i = 0; i < 7; i++) {
                if (base[j].charAt(i) != 'X') {
                    continue;
                }
                int u = i;
                int v = j;
                for (int k = 0; k < turns; k++) {
                    int t = u;
                    u = 6 - v;
                    v = t;
                }
                g.fill(x + u, y + v, x + u + 1, y + v + 1, colour);
            }
        }
    }
}
