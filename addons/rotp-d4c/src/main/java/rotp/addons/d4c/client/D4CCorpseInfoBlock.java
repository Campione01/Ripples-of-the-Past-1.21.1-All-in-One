package rotp.addons.d4c.client;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.network.SaintCorpseXrayGlowPayload;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/**
 * The player's own Saint's Corpse on the JoJo menu's Stand info page (owner's call, 2026-12-04), in place of the effect
 * icon the game screen no longer shows: the ten parts as a body, the ones held lit, the whole of it framed in gold when he
 * holds the complete corpse, and beside it what the parts grant, with their levels. Each part's hover text is its name
 * and what it does. Only on a server that runs D4C.
 * <p>
 * The owner sees the carried and worn parts, and the server's snapshot of the parts absorbed into the body.
 * The core's page takes this block by its four methods (StandInfoBlocks, registered by IMC in D4CCorpseEffectClient).
 */
public final class D4CCorpseInfoBlock {
    private static final int TITLE = 11;
    private static final int LIST_GAP = 5;
    private static final int LINE = 9;
    private static final int GOLD = 0xFFC8961E;
    private static final int DARK = 0xFFCFC6B2;
    // where the page last drew the block: it asks for the hover text with the pointer only
    private int lastX = Integer.MIN_VALUE;
    private int lastY;

    public boolean visible() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        return mc.player != null && connection != null && connection.hasChannel(SaintCorpseXrayGlowPayload.TYPE);
    }

    public int height(int width) {
        Minecraft mc = Minecraft.getInstance();
        int lines = mc.player != null ? effectLines(mc.font, mc.player, listWidth(width)).size() : 0;
        return TITLE + Math.max(D4CCorpseFigure.HEIGHT + 2, lines * LINE);
    }

    public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY) {
        lastX = x;
        lastY = y;
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        boolean[] held = held(player);
        boolean complete = complete(player, held);
        int count = 0;
        for (boolean part : held) {
            if (part) count++;
        }
        int ink = complete ? GOLD : PaperKit.INK;
        graphics.drawString(font, Component.translatable("effect.rotp_d4c.saints_corpse"), x, y, ink, false);
        String tally = count + "/" + held.length;
        graphics.drawString(font, tally, x + width - font.width(tally), y, ink, false);

        int fx = x + 1;
        int fy = y + TITLE + 1;
        if (complete) {
            graphics.renderOutline(fx - 1, fy - 1, D4CCorpseFigure.WIDTH + 2, D4CCorpseFigure.HEIGHT + 2, GOLD);
        }
        for (int part = 0; part < held.length; part++) {
            int px = fx + D4CCorpseFigure.x(part);
            int py = fy + D4CCorpseFigure.y(part);
            graphics.fill(px, py, px + D4CCorpseFigure.PIP, py + D4CCorpseFigure.PIP, held[part] ? GOLD : DARK);
        }

        List<FormattedCharSequence> lines = effectLines(font, player, listWidth(width));
        int lx = listX(x);
        int ly = y + TITLE;
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, line, lx, ly, PaperKit.INK, false);
            ly += LINE;
        }
    }

    public List<Component> hover(int mouseX, int mouseY) {
        Player player = Minecraft.getInstance().player;
        if (player == null || lastX == Integer.MIN_VALUE) {
            return List.of();
        }
        int dx = mouseX - lastX;
        int dy = mouseY - lastY;
        if (dy < TITLE) {
            return describe(D4CAddon.COMPLETE_SAINT_CORPSE.get());
        }
        int part = D4CCorpseFigure.at(dx - 1, dy - TITLE - 1);
        if (part >= 0) {
            return describe(D4CSaintCorpse.parts().get(part));
        }
        if (dx >= listX(0)) {
            List<Component> all = new ArrayList<>();
            all.add(Component.translatable("effect.rotp_d4c.saints_corpse.parts"));
            all.addAll(plain(D4CCorpseEffectClient.partLines(player.getActiveEffects())));
            return all.size() > 1 ? all : List.of();
        }
        return List.of();
    }

    // the item's name, then what it does and its limits, as its own tooltip says
    private static List<Component> describe(Item item) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(item.getDescriptionId()));
        String effect = Component.translatable(item.getDescriptionId() + ".tooltip.effect").getString();
        for (String line : effect.split("\n")) {
            if (!line.isBlank()) lines.add(Component.literal(line));
        }
        return lines;
    }

    private static List<FormattedCharSequence> effectLines(Font font, Player player, int width) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component line : plain(D4CCorpseEffectClient.partLines(player.getActiveEffects()))) {
            lines.addAll(CjkText.split(font, line, width));
        }
        return lines;
    }

    // the effect names in the page's ink, not the inventory's grey
    private static List<Component> plain(List<Component> lines) {
        List<Component> out = new ArrayList<>();
        for (Component line : lines) {
            out.add(Component.literal(line.getString()));
        }
        return out;
    }

    private static int listX(int x) {
        return x + D4CCorpseFigure.WIDTH + 2 + LIST_GAP;
    }

    private static int listWidth(int width) {
        return width - D4CCorpseFigure.WIDTH - 2 - LIST_GAP;
    }

    static boolean[] held(Player player) {
        List<Item> parts = D4CSaintCorpse.parts();
        int absorbed = D4CCorpsePartsClient.absorbedMask(player);
        boolean[] held = new boolean[parts.size()];
        for (int part = 0; part < held.length; part++) {
            held[part] = (absorbed & (1 << part)) != 0
                    || D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(parts.get(part)));
        }
        return held;
    }

    private static boolean complete(Player player, boolean[] held) {
        if (D4CPhase2BService.hasCorpseItem(player, D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
            return true;
        }
        for (boolean part : held) {
            if (!part) return false;
        }
        return true;
    }
}
