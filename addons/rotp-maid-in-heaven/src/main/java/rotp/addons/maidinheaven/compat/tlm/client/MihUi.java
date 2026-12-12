package rotp.addons.maidinheaven.compat.tlm.client;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * MiH's pieces of Touhou Little Maid's GUI look, drawn from MiH's own sprites (assets/rotp_maid_in_heaven/textures/gui/
 * sprites/tlm, made by tools/make_mih_sprites.py from TLM's colour codes; no TLM texture is used): grey buttons with
 * cut corners that turn lavender under the mouse, khaki setting rows with a teal value cell, recessed cells for icons,
 * TLM's brown list and the raised top tab. Text follows TLM: dark and shadowless on grey and khaki, white with a shadow
 * on khaki title bars, teal and lavender.
 */
public final class MihUi {
    public static final int TEXT_DARK = 0xFF404040;
    public static final int TEXT_ROW = 0xFF444444;
    public static final int TEXT_SOFT = 0xFF6B6B6B;
    public static final int TEXT_LIGHT = 0xFFFFFFFF;
    public static final int TEXT_DISABLED = 0xFF8A8A8A;
    public static final int TEXT_HINT = 0xFF8B8B8B;
    /** TLM's green for a setting's value (MaidConfigButton). */
    public static final int TEXT_VALUE = 0xFF55FF55;
    /** A refusal on the page: dark red, which reads on TLM's grey card and on khaki. */
    public static final int TEXT_REFUSAL = 0xFF9E1B1B;

    public static final ResourceLocation BUTTON = sprite("button");
    public static final ResourceLocation BUTTON_HOVER = sprite("button_hover");
    public static final ResourceLocation BUTTON_DISABLED = sprite("button_disabled");
    public static final ResourceLocation BUTTON_CONFIRM = sprite("button_confirm");
    public static final ResourceLocation BUTTON_PRESSED = sprite("button_pressed");
    public static final ResourceLocation CELL = sprite("cell");
    public static final ResourceLocation ROW = sprite("row");
    public static final ResourceLocation VALUE_HOVER = sprite("value_hover");
    public static final ResourceLocation LIST_CELL = sprite("list_cell");
    public static final ResourceLocation WELL = sprite("well");
    public static final ResourceLocation SLOT = sprite("slot");
    public static final ResourceLocation ARROW_LEFT = sprite("arrow_left");
    public static final ResourceLocation ARROW_RIGHT = sprite("arrow_right");
    public static final ResourceLocation LOCK = sprite("lock");
    public static final ResourceLocation SEARCH = sprite("search");
    public static final ResourceLocation TAB_RAISED = sprite("tab_raised");

    public static final int ARROW_WIDTH = 5;
    public static final int ARROW_HEIGHT = 9;
    public static final int LOCK_SIZE = 11;
    public static final int SEARCH_SIZE = 9;
    public static final int SLOT_SIZE = 18;
    public static final int TAB_WIDTH = 24;
    public static final int TAB_HEIGHT = 26;
    public static final int HEAD = 16;

    @Nullable
    private static Component notice;
    private static long noticeUntil;
    private static boolean listening;

    private MihUi() {}

    /** From the first of her pages on, the server's refusals in the action bar, which her pages cover, are kept for them. */
    static void listenForNotices() {
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener(MihUi::onSystemChat);
        }
    }

    private static void onSystemChat(ClientChatReceivedEvent.System event) {
        Screen screen = Minecraft.getInstance().screen;
        if (event.isOverlay() && (screen instanceof MihPanelScreen || screen instanceof MihBackpackScreen)
                && event.getMessage().getContents() instanceof TranslatableContents contents
                && MihPageRules.showsOnPage(contents.getKey())) {
            notice = event.getMessage();
            noticeUntil = Util.getMillis() + MihPageRules.NOTICE_MS;
        }
    }

    /** The refusal her open page shows now, or null. */
    @Nullable
    static Component notice() {
        return Util.getMillis() < noticeUntil ? notice : null;
    }

    static void clearNotice() {
        notice = null;
        noticeUntil = 0L;
    }

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(MaidInHeavenAddon.MOD_ID, "tlm/" + name);
    }

    public static void sprite(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blitSprite(sprite, x, y, width, height);
    }

    /** A grey TLM button: disabled, red while it waits for a second click, lavender under the mouse. */
    public static ResourceLocation buttonSprite(boolean active, boolean hovered, boolean confirm) {
        return !active ? BUTTON_DISABLED : confirm ? BUTTON_CONFIRM : hovered ? BUTTON_HOVER : BUTTON;
    }

    public static int buttonText(boolean active, boolean hovered, boolean confirm) {
        return !active ? TEXT_DISABLED : confirm || hovered ? TEXT_LIGHT : TEXT_DARK;
    }

    public static boolean buttonShadow(boolean active, boolean hovered, boolean confirm) {
        return active && (confirm || hovered);
    }

    /**
     * One line inside {@code minX..maxX}, centred when {@code centred}, else from the left; a line too long scrolls back
     * and forth as vanilla's buttons do.
     */
    public static void line(GuiGraphics graphics, Font font, Component text, int minX, int minY, int maxX, int maxY,
            int colour, boolean shadow, boolean centred) {
        int width = font.width(text);
        int y = (minY + maxY - 9) / 2 + 1;
        int room = maxX - minX;
        if (width > room) {
            int overflow = width - room;
            double seconds = Util.getMillis() / 1000.0D;
            double period = Math.max(overflow * 0.5D, 3.0D);
            double phase = Math.sin(Math.PI / 2.0D * Math.cos(Math.PI * 2.0D * seconds / period)) / 2.0D + 0.5D;
            int offset = (int) Mth.lerp(phase, 0.0D, overflow);
            graphics.enableScissor(minX, minY, maxX, maxY);
            graphics.drawString(font, text, minX - offset, y, colour, shadow);
            graphics.disableScissor();
        }
        else {
            graphics.drawString(font, text, centred ? minX + (room - width) / 2 : minX, y, colour, shadow);
        }
    }

    /** One line cut with "..." where it would run past {@code width}. */
    public static FormattedCharSequence clip(Font font, Component text, int width) {
        if (font.width(text) <= width) {
            return text.getVisualOrderText();
        }
        FormattedText cut = FormattedText.composite(
                font.substrByWidth(text, width - font.width(CommonComponents.ELLIPSIS)), CommonComponents.ELLIPSIS);
        return Language.getInstance().getVisualOrder(cut);
    }

    /** The Stand's own head (its skin's icon), 16 x 16; nothing when there is no Stand or no skin. */
    public static void standHead(GuiGraphics graphics, @Nullable StandInstance stand, int x, int y) {
        if (stand == null || !stand.standExists()) {
            return;
        }
        StandSkinsLoader skins = StandSkinsLoader.getInstance();
        StandSkin skin = skins != null ? skins.getSkin(stand) : null;
        if (skin == null) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        skin.getStandIcon().render(graphics.pose(), x, y);
    }

    /** The plain name of a Stand for dark text (the skin's colour would not read on khaki). */
    public static Component standName(@Nullable StandInstance stand, Component none) {
        if (stand == null) {
            return none;
        }
        Component name = stand.getStandName(false);
        return name != null ? Component.literal(name.getString()) : none;
    }
}
