package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwFeedback;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.EffectView;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.Portraits;
import rotp.addons.twoh.overwrite.IconItems;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hamonkit.HamonColors;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

/**
 * The Truth Page's look in the core's Hamon window kit, in the Over Heaven theme (R775: platinum with gold): the kit's
 * frame, its title on the frame and its tabs on the left; the theme's sacred inside painted for the window's size
 * ({@link SacredPage}); vanilla's buttons, tick boxes and tooltips; the theme's own colours for everything written on
 * the inside, moved by the kit until they read on every tone of the inside as painted. Drawn
 * rough as before (owner, 2026-11-27: no large solid blocks): a chosen row, tile or choice is a one-pixel frame with
 * its corners left out (a chosen row also gets a pointer in the margin), the row under the mouse a dotted line; sliders
 * and folds are lines on the inside; a note is its glyph and its words, with no panel behind. Everything is in GUI
 * pixels.
 */
public final class PageDraw {
    // the paper style's colours until the first frame takes the theme's
    static int INK = PaperKit.INK;
    static int INK_SOFT = PaperKit.INK_SOFT;
    static int INK_FAINT = PaperKit.INK_FAINT;
    static int LINE = PaperKit.LINE;
    static int LINE_SOFT = PaperKit.LINE_SOFT;
    static int PANEL = PaperKit.PANEL;
    static int PAPER = PaperKit.PAPER;
    static int PAPER_LIGHT = PaperKit.PAPER_LIGHT;
    static int ACCENT = PaperKit.ACCENT;
    static int ACCENT_FILL = PaperKit.ACCENT_FILL;
    static int ERROR = PaperKit.ERROR;
    static int PENDING = PaperKit.PENDING;
    static final int HOVER = PaperKit.HOVER;
    /** A health bar's fill: the theme's red. */
    static int HEALTH = PaperKit.ERROR;
    /** Text on the inside has a shadow only where the inside is dark. */
    static boolean SHADOW;
    /** Vanilla's button and its label colours. */
    private static final WidgetSprites BUTTON = new WidgetSprites(
            ResourceLocation.withDefaultNamespace("widget/button"),
            ResourceLocation.withDefaultNamespace("widget/button_disabled"),
            ResourceLocation.withDefaultNamespace("widget/button_highlighted"));
    private static final int BUTTON_TEXT = 0xFFFFFFFF;
    private static final int BUTTON_TEXT_OFF = 0xFFA0A0A0;
    private static final int CHIP_TEXT = 0xFFE0E0E0;
    @Nullable
    private static HamonTheme used;
    /** The Over Heaven theme's tile: a theme drawn with it gets the sacred inside, painted per size. */
    static final ResourceLocation HEAVEN_TILE = sprite("textures/gui/hamon_kit/heaven.png");
    /** The insides painted lately, newest last; a window keeps its size, so a few cover a session. */
    private static final List<Painted> PAINTED = new ArrayList<>();
    private static final int PAINTED_KEPT = 4;
    /** The base theme the painted insides were read with, and the inside the last window showed. */
    @Nullable
    private static HamonTheme paintedFor;
    @Nullable
    private static Painted shown;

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

    // ---------------------------------------------------------------------------------------------- the theme
    /**
     * The Over Heaven window: the theme of his own skin while he is The World Over Heaven, else the Stand's default
     * skin's (an ally answering a prompt may have no Stand at all).
     */
    static HamonTheme theme() {
        StandSkinsLoader loader = StandSkinsLoader.getInstance();
        StandSkin skin = loader != null ? StandSkinsLoader.getCurSkin() : null;
        if ((skin == null || !StandIcons.TWOH.equals(skin.standTypeId)) && loader != null) {
            skin = loader.getDefaultSkin(StandIcons.TWOH);
        }
        return HamonThemes.of(skin);
    }

    /**
     * Takes this frame's theme and, when it changed, the page's colours from it: on the sacred inside the last window
     * painted, the theme read from that inside's own tones.
     */
    static HamonTheme use() {
        HamonTheme base = theme();
        HamonTheme theme = shown != null && paintedFor == base ? shown.theme() : base;
        if (theme != used) {
            used = theme;
            colours(theme);
        }
        return theme;
    }

    /** The page's colours as the theme gives them, for the time-flow tab's drawing in its own package. */
    public record Look(int ink, int inkSoft, int inkFaint, int lineSoft, int error, int pending, boolean shadow) {}

    public static Look look() {
        use();
        return new Look(INK, INK_SOFT, INK_FAINT, LINE_SOFT, ERROR, PENDING, SHADOW);
    }

    private static void colours(HamonTheme t) {
        INK = 0xFF000000 | t.text;
        INK_SOFT = 0xFF000000 | t.soft;
        ACCENT = 0xFF000000 | t.heading;
        ACCENT_FILL = 0xFF000000 | t.partFill();
        ERROR = 0xFF000000 | t.bad;
        PENDING = 0xFF000000 | t.wait;
        HEALTH = ERROR;
        SHADOW = t.shadow;
        if (t.lightInside) {
            INK_FAINT = 0xFF000000 | HamonColors.mixed(t.soft, t.main, 0.55);
            LINE = 0xFF000000 | HamonColors.scaled(t.main, 0.55);
            LINE_SOFT = 0xFF000000 | HamonColors.scaled(t.main, 0.75);
            PANEL = 0xFF000000 | t.selectionFill;
            PAPER = 0xFF000000 | HamonColors.lightened(t.main, 0.6);
            PAPER_LIGHT = 0xFF000000 | HamonColors.lightened(t.main, 0.8);
        }
        else {
            INK_FAINT = 0xFF000000 | HamonColors.mixed(t.soft, t.main, 0.55);
            LINE = 0xFF000000 | HamonColors.lightened(t.main, 0.45);
            LINE_SOFT = 0xFF000000 | HamonColors.lightened(t.main, 0.25);
            PANEL = 0xFF000000 | HamonColors.lightened(t.main, 0.15);
            PAPER = 0xFF000000 | HamonColors.scaled(t.main, 0.6);
            PAPER_LIGHT = 0xFF000000 | HamonColors.scaled(t.main, 0.4);
        }
    }

    // ---------------------------------------------------------------------------------------------- the window
    static HamonLayout.Box box(PageLayout l) {
        return new HamonLayout.Box(l.x(), l.y(), l.w(), l.h());
    }

    /**
     * The window's inside, first, under everything written on it: in the Over Heaven theme the sacred inside painted for
     * its size (the page's colours then read from it), in another skin's theme that theme's tile.
     */
    static void window(GuiGraphics g, PageLayout l) {
        HamonLayout.Box inside = box(l).inside();
        HamonTheme base = theme();
        if (!HEAVEN_TILE.equals(base.spec.tile())) {
            shown = null;
            HamonWindow.inside(g, use(), inside);
            return;
        }
        shown = painted(base, inside.width(), inside.height());
        use();
        g.blit(shown.texture(), inside.x(), inside.y(), 0F, 0F, inside.width(), inside.height(), inside.width(),
                inside.height());
    }

    /** A sacred inside painted for one size, and the page's theme read from its tones. */
    private record Painted(int w, int h, ResourceLocation texture, HamonTheme theme) {}

    private static Painted painted(HamonTheme base, int w, int h) {
        if (paintedFor != base) {
            PAINTED.forEach(PageDraw::release);
            PAINTED.clear();
            paintedFor = base;
        }
        for (Painted p : PAINTED) {
            if (p.w() == w && p.h() == h) {
                return p;
            }
        }
        int[] pixels = SacredPage.inside(w, h);
        NativeImage image = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = pixels[y * w + x];
                // NativeImage keeps 0xAABBGGRR
                image.setPixelRGBA(x, y, argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >> 16 & 0xFF);
            }
        }
        ResourceLocation id = TheWorldOverHeavenAddon.id("truth_page/inside_" + w + "x" + h);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        Painted p = new Painted(w, h, id, new HamonTheme(base.spec, pixels, w));
        PAINTED.add(p);
        if (PAINTED.size() > PAINTED_KEPT) {
            release(PAINTED.remove(0));
        }
        return p;
    }

    private static void release(Painted p) {
        if (p == shown) {
            shown = null;
        }
        Minecraft.getInstance().getTextureManager().release(p.texture());
    }

    /** The frame over the inside's edges: after the content, before the tabs. */
    static void frame(GuiGraphics g, PageLayout l) {
        HamonWindow.frame(g, use(), box(l));
    }

    /** The frame with a title on it. */
    static void frame(GuiGraphics g, PageLayout l, Component title) {
        frame(g, l);
        HamonWindow.title(g, font(), title, box(l));
    }

    /** The rule between the two columns. */
    static void divider(GuiGraphics g, PageLayout l) {
        g.fill(l.divider(), l.top(), l.divider() + 1, l.bottom(), LINE_SOFT);
    }

    /** The kit's left tab at {@code index}, in the frame's colour; the chosen one joins the window. */
    static void tab(GuiGraphics g, PageLayout l, int index, boolean chosen) {
        HamonWindow.leftTab(g, use(), box(l), index, chosen);
    }

    /** Where a tab's 16 px icon goes. */
    static int tabIconX(PageLayout l) {
        return HamonWindow.leftTabX(box(l)) + 10;
    }

    static int tabIconY(PageLayout l, int index) {
        return HamonWindow.leftTabY(box(l), index) + 6;
    }

    static int tabAt(PageLayout l, double mouseX, double mouseY, int count) {
        for (int i = 0; i < count; i++) {
            if (HamonWindow.overLeftTab(box(l), i, mouseX, mouseY)) {
                return i;
            }
        }
        return -1;
    }

    // ---------------------------------------------------------------------------------------------- text
    static void text(GuiGraphics g, Component text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, SHADOW);
    }

    static void text(GuiGraphics g, String text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, SHADOW);
    }

    static void text(GuiGraphics g, FormattedCharSequence text, int x, int y, int colour) {
        g.drawString(font(), text, x, y, colour, SHADOW);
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
        g.drawString(font(), text, right - font().width(text), y, colour, SHADOW);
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
        g.drawString(font(), fit(text, maxWidth), x, y, colour, SHADOW);
    }

    /** Wrapped text; lines past {@code bottom} are left out. Returns the height it took. */
    static int wrap(GuiGraphics g, Component text, int x, int y, int width, int colour, int bottom) {
        List<FormattedCharSequence> lines = PageText.split(text, width);
        int drawn = 0;
        for (FormattedCharSequence line : lines) {
            if (y + drawn * 10 + 9 > bottom) {
                break;
            }
            g.drawString(font(), line, x, y + drawn * 10, colour, SHADOW);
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
     * The hover window (ui-text TEXT-RULES): vanilla's tooltip, its lines wrapped at {@link #HOVER_TEXT_W}, by the
     * pointer and above everything else on the screen.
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
        // vanilla's background reaches 3 px past the box it is given
        TooltipRenderUtil.renderTooltipBackground(g, at[0] + 3, at[1] + 3, w - 6, h - 6, 0);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font(), lines.get(i), at[0] + 1 + HoverClock.PAD, at[1] + 1 + HoverClock.PAD + i * 10,
                    0xFFFFFFFF, true);
        }
        g.pose().popPose();
    }

    // ---------------------------------------------------------------------------------------------- controls
    /** Vanilla's button: its sprite lit under the mouse, greyed while it cannot be used; a white, shadowed label. */
    public static int button(GuiGraphics g, Component label, int x, int y, int w, int h, boolean active,
            boolean hovered, @Nullable ResourceLocation icon) {
        RenderSystem.enableBlend();
        g.blitSprite(BUTTON.get(active, active && hovered), x, y, w, h);
        int pad = 0;
        if (icon != null) {
            g.blitSprite(icon, x + 4, y + (h - 7) / 2, 7, 7);
            pad = 10;
        }
        int tw = width(label);
        int left = x + 2 + pad;
        int tx = Math.max(left, left + (w - 4 - pad - tw) / 2);
        g.drawString(font(), fit(label, x + w - 2 - tx), tx, y + (h - 8) / 2, active ? BUTTON_TEXT : BUTTON_TEXT_OFF,
                true);
        RenderSystem.disableBlend();
        return w;
    }

    static int buttonWidth(Component label, boolean icon) {
        return width(label) + 12 + (icon ? 10 : 0);
    }

    /** The room for the name on a {@link #choiceButton} at {@code x}, {@code w} wide, when it starts at {@code nameX}. */
    static int choiceRoom(int nameX, int x, int w) {
        return x + w - 14 - nameX;
    }

    /** A button, 18 high, that names what is chosen from a list and opens it; greyed while there is nothing to choose. */
    static void choiceButton(GuiGraphics g, Component name, int nameX, int x, int y, int w, boolean active, boolean hovered) {
        button(g, Component.empty(), x, y, w, 18, active, hovered, null);
        fitText(g, name, nameX, y + 5, choiceRoom(nameX, x, w), INK);
        arrow(g, x + w - 11, y + 6, 4, active ? INK_SOFT : INK_FAINT);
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

    /** A choice: vanilla's button; while on, a gold rim inside it and a line under its word. */
    static void filter(GuiGraphics g, Component label, int x, int y, int w, int h, boolean on, boolean hovered) {
        filter(g, label, x, y, w, h, on, hovered, false);
    }

    /** Room a locked choice keeps at its right edge for the lock glyph (7 px and a gap). */
    static final int LOCK_ROOM = 9;

    /** A choice chip's width: its word and margins, and the lock's own room when locked. */
    static int chipWidth(Component label, boolean locked) {
        return width(label) + 8 + (locked ? LOCK_ROOM : 0);
    }

    /** As above; a locked choice draws its lock in room of its own, never over the word, and a longer word is cut. */
    public static void filter(GuiGraphics g, Component label, int x, int y, int w, int h, boolean on,
            boolean hovered, boolean locked) {
        RenderSystem.enableBlend();
        g.blitSprite(BUTTON.get(true, hovered), x, y, w, h);
        RenderSystem.disableBlend();
        if (on) {
            rim(g, x, y, w, h);
        }
        int room = locked ? LOCK_ROOM : 0;
        int tw = Math.min(width(label), w - room - 4);
        int tx = x + (w - room - tw) / 2;
        int ty = y + (h - 8) / 2;
        int colour = on ? BUTTON_TEXT : CHIP_TEXT;
        g.drawString(font(), fit(label, tw), tx, ty, colour, true);
        if (on && tw > 0) {
            g.fill(tx, ty + 9, tx + tw, ty + 10, colour);
        }
        if (locked) {
            PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + w - LOCK_ROOM, y + (h - 12) / 2, CHIP_TEXT);
        }
    }

    /** A chosen choice's rim: the theme's gold one pixel inside the button's outline. */
    private static void rim(GuiGraphics g, int x, int y, int w, int h) {
        notch(g, x + 1, y + 1, w - 2, h - 2, 0xFF000000 | use().spec.accent());
    }

    /** A choice with an icon instead of a word: a 9 px glyph at its size, a larger one at 16; a gold rim while on. */
    static void iconFilter(GuiGraphics g, ResourceLocation icon, int iconSize, int x, int y, int size, boolean on,
            boolean hovered) {
        RenderSystem.enableBlend();
        g.blitSprite(BUTTON.get(true, hovered), x, y, size, size);
        g.blitSprite(icon, x + (size - iconSize) / 2, y + (size - iconSize) / 2, iconSize, iconSize);
        RenderSystem.disableBlend();
        if (on) {
            rim(g, x, y, size, size);
        }
    }

    /** A choice that cannot be taken (the time-flow tab's scopes): vanilla's greyed button, the word, the lock after it. */
    public static void lockedChoice(GuiGraphics g, Component label, int x, int y, int w, int h) {
        button(g, Component.empty(), x, y, w, h, false, false, null);
        g.drawString(font(), label, x + (w - LOCK_ROOM - width(label)) / 2, y + (h - 8) / 2, BUTTON_TEXT_OFF, true);
        PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + w - LOCK_ROOM, y + (h - 12) / 2, BUTTON_TEXT_OFF);
    }

    /** A tick box sunk into the inside as an inventory slot is, the check in vanilla's green when ticked. */
    public static void tickBox(GuiGraphics g, int x, int y, boolean on, boolean hovered) {
        g.fill(x, y, x + BOX, y + BOX, 0xFF373737);
        g.fill(x + 1, y + 1, x + BOX, y + BOX, 0xFFFFFFFF);
        g.fill(x + 1, y + 1, x + BOX - 1, y + BOX - 1, hovered ? 0xFFA0A0A0 : 0xFF8B8B8B);
        if (on) {
            for (int i = 0; i < CHECK.length; i += 2) {
                g.fill(x + CHECK[i], y + CHECK[i + 1], x + CHECK[i] + 1, y + CHECK[i + 1] + 2, 0xFF1E8C1E);
            }
        }
    }

    /** The check's columns (x, top y), each two pixels high. */
    private static final int[] CHECK = {2, 4, 3, 5, 4, 6, 5, 5, 6, 4, 7, 3, 8, 2};

    static void star(GuiGraphics g, int x, int y, boolean on) {
        RenderSystem.enableBlend();
        g.blitSprite(on ? STAR_ON : STAR_OFF, x, y, 9, 9);
        RenderSystem.disableBlend();
    }

    /** The core's small cross (StandSkillsScreen), for forgetting a row or clearing the search. */
    public static void cross(GuiGraphics g, int x, int y, boolean hovered) {
        RenderSystem.enableBlend();
        g.blitSprite(hovered ? CROSS_HOVER : CROSS, x, y, 8, 8);
        RenderSystem.disableBlend();
    }

    /** A fold: the chevron, the name in the heading's gold, the count in soft ink, a dotted rule to the end. */
    public static void fold(GuiGraphics g, int x, int y, int w, Component label, int count, boolean open) {
        PaperKit.glyph(g, open ? PaperKit.Glyph.CHEVRON_DOWN : PaperKit.Glyph.CHEVRON_RIGHT, x, y, INK_SOFT);
        int tx = x + 11;
        text(g, label, tx, y + 1, ACCENT);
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

    /** A closed fold that says in soft ink at its end what it holds: whole, or not at all where that has no room. */
    static void closedFold(GuiGraphics g, int x, int y, int w, Component label, Component holds) {
        int after = 11 + width(label) + 4;
        // the last letter's own pixel of air may stand outside the column
        int held = width(holds) - 1;
        boolean fits = after + held <= w;
        fold(g, x, y, fits ? w - held - 3 : w, label, -1, false);
        if (fits) {
            text(g, holds, x + w - held, y + 1, INK_SOFT);
        }
    }

    /** A chosen row: a gold frame, its corners out, the pointer left of it; the row under the mouse: a dotted line. */
    public static void rowBack(GuiGraphics g, int x, int y, int w, int h, boolean chosen, boolean hovered) {
        if (chosen) {
            notch(g, x, y, w, h, ACCENT);
            pointer(g, x - 3, y + h / 2 - 2, ACCENT);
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

    /**
     * What came of a write, as a band: why not, or to what limit. Returns its height, 0 when there is nothing to tell:
     * what was written in full stands on the target (owner, 2026-12-22).
     */
    static int receipt(GuiGraphics g, OwModel.Result told, int x, int y, int w) {
        Note note = Note.of(told);
        return note == null ? 0 : note.draw(g, x, y, w);
    }

    /** What the page answers to a press, as a band: done, or why not. Returns its height. */
    static int answer(GuiGraphics g, Component line, boolean done, int x, int y, int w) {
        return Note.answer(line, done).draw(g, x, y, w);
    }

    /** What a {@link #band} says: its words, its glyph and that glyph's colour. */
    record Note(Component text, PaperKit.Glyph glyph, int colour) {
        /** What came of a write; null when there is nothing to tell. */
        @Nullable
        static Note of(OwModel.Result told) {
            Component line = told.code() == ResultCode.SUCCESS ? null : OwFeedback.line(List.of(told));
            return line == null ? null : answer(line, told.succeeded());
        }

        static Note answer(Component line, boolean done) {
            return new Note(line, done ? PaperKit.Glyph.CHECK : PaperKit.Glyph.WARNING, done ? INK : ERROR);
        }

        static Note locked(Component why) {
            return new Note(why, PaperKit.Glyph.LOCK, INK_SOFT);
        }

        int height(int w) {
            return bandHeight(text, w);
        }

        int draw(GuiGraphics g, int x, int y, int w) {
            return band(g, x, y, w, text, glyph, colour, null);
        }
    }

    /** A slider in ink: its frame, a dotted track up to a 2 px handle, the value in the middle, beside the handle when
     * the handle would cross it. */
    public static void slider(GuiGraphics g, int x, int y, int w, int h, double frac, String label, boolean hot) {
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

    /** A kind's glyph and word, without a box ("✱ event", "∞ state", "⧖ process"), then a note if given. */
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
    /**
     * The kit's bar: the theme's track and vanilla's thumb in the frame's colour, a pixel wider than the column the
     * paper bar had, into the gap before the rows.
     */
    public static void scrollbar(GuiGraphics g, PaperScroll s, int x, int top, int bottom, boolean hot) {
        if (!s.scrolls()) {
            return;
        }
        HamonWindow.scrollBar(g, use(), x + PaperScroll.BAR_W - HamonLayout.SCROLL_BAR_WIDTH, top, bottom - top,
                s.thumbTop(), s.thumbHeight());
    }

    /** The core's empty_scroll shadows where a list goes on past its top or its bottom. */
    public static void shadows(GuiGraphics g, PaperScroll s, int x, int w, int top, int bottom) {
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

    /**
     * A creature's icon, 16 x 16: a player's face (the tracked player's skin, else the default one), else the creature
     * itself ({@link Portraits}), else the item that stands for it ({@link IconItems}: a minecart, a boat, a vessel's
     * block or item), else a plain glyph. A faded icon (the dead) is washed with the inside's colour.
     */
    public static void typeIcon(GuiGraphics g, ResourceLocation type, int entityId, int x, int y, boolean faded) {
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
                SpawnEggItem.byId(entityType) != null, OwState.isCreature(entityType))) {
            LifeformPortrait.render(g, live != null && live.getType() == entityType ? live : null, type, x, y, size,
                    false, 1.0F);
        }
        else {
            Item stand = IconItems.of(type);
            if (stand == null && entityType != null && minecraft.level != null) {
                stand = OverwriteEntityCatalogue.thing(entityType, minecraft.level);
            }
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
            g.fill(x, y, x + size, y + size, 0xA0000000 | use().main);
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
