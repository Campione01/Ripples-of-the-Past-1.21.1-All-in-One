package rotp.addons.d4c.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.network.AbsorbedCorpsePartsPayload;
import rotp.addons.d4c.network.OpenCompanionCorpsePayload;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.config.client.screen.PaperKit;

/** Each open page owns its selection. A companion page uses only the body snapshot sent by the server. */
public final class D4CCorpseInfoBlock {
    private static final int TITLE = 16;
    private static final int LIST_X = D4CCorpseFigure.WIDTH + 8;
    private static final int PACK_X = LIST_X + 7;
    private static final int PACK_Y = 12;
    private static final int LINE = 10;
    private static final int FOOTER = TITLE + D4CCorpseFigure.HEIGHT + 12;
    private static final int GOLD = 0xFFC8961E;
    private static final int HEADER_HINT = -2;
    private static final int EFFECTS_HINT = -3;
    private static final int LOVE_TRAIN_HINT = -4;
    final D4CCorpseFigure figure;
    final Component title;
    final Optional<Boolean> vesselAllowed;
    private int figureX;
    private int figureY;
    private int effectsBottom;

    public D4CCorpseInfoBlock() {
        figure = new D4CCorpseFigure();
        title = Component.translatable("effect.rotp_d4c.saints_corpse");
        vesselAllowed = Optional.empty();
    }

    D4CCorpseInfoBlock(OpenCompanionCorpsePayload companion) {
        figure = new D4CCorpseFigure(companion.entityId(), companion.petId(), companion.mask());
        title = Component.translatable("screen.rotp_d4c.corpse.companion", companion.displayName());
        vesselAllowed = companion.vesselAllowed();
    }

    public static boolean visible() {
        Minecraft mc = Minecraft.getInstance();
        var connection = mc.getConnection();
        return mc.player != null && connection != null && connection.hasChannel(AbsorbedCorpsePartsPayload.TYPE);
    }

    public int height(int width) {
        return FOOTER + LINE;
    }

    void syncOwner() {
        Player player = Minecraft.getInstance().player;
        if (figure.companionId == null) {
            figure.syncOwner(D4CCorpsePartsClient.absorbedMask(player));
        }
        else if (player != null) {
            var inventory = player.getInventory().items;
            figure.syncInventory(slot -> {
                if (slot >= inventory.size()) return null;
                ItemStack stack = inventory.get(slot);
                return D4CSaintCorpse.isCorpse(stack) ? D4CSaintCorpse.id(stack.getItem()) : null;
            });
        }
    }

    boolean select(int mouseX, int mouseY) {
        int dx = mouseX - figureX;
        int dy = mouseY - figureY;
        if (figure.companionId != null && dx >= PACK_X) return figure.selectCarried(dx - PACK_X, dy - PACK_Y);
        if (figure.companionId == null) syncOwner();
        return figure.select(dx, dy);
    }

    public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return;
        syncOwner();
        boolean self = figure.companionId == null;
        Component tally = Component.translatable("message.rotp_d4c.custody.slot.absorbed")
                .append(" " + figure.absorbedCount() + "/" + D4CCorpseFigure.count());
        int titleWidth = self ? width - font.width(tally) - 6 : width;
        graphics.drawString(font, PaperKit.oneLine(font, title.getString(), titleWidth), x, y, PaperKit.INK, false);
        int tallyX = self ? x + width - font.width(tally) : x + (width - font.width(tally)) / 2;
        graphics.drawString(font, tally, tallyX, self ? y : y + FOOTER, PaperKit.INK_SOFT, false);

        figureX = x + 1;
        figureY = y + TITLE;
        int pointed = D4CCorpseFigure.at(mouseX - figureX, mouseY - figureY);
        List<Item> parts = D4CSaintCorpse.parts();
        for (int part = 0; part < parts.size(); part++) {
            int px = figureX + D4CCorpseFigure.x(part);
            int py = figureY + D4CCorpseFigure.y(part);
            int size = D4CCorpseFigure.PIP;
            boolean absorbed = figure.absorbed(part);
            int fill = !absorbed ? PaperKit.PANEL : part == pointed ? PaperKit.ACCENT_FILL : PaperKit.PAPER_LIGHT;
            graphics.fill(px, py, px + size, py + size, fill);
            graphics.renderOutline(px, py, size, size, absorbed ? GOLD : PaperKit.LINE);
            if (absorbed) graphics.renderItem(new ItemStack(parts.get(part)), px + 1, py + 1);
            if (part == figure.selected()) {
                graphics.renderOutline(px - 1, py - 1, size + 2, size + 2, PaperKit.ACCENT);
            }
        }
        if (!self) {
            drawInventory(graphics, font, player, mouseX, mouseY);
            return;
        }

        effectsBottom = figureY;
        for (FormattedCharSequence line : effectLines(font, player, width - LIST_X)) {
            if (effectsBottom + LINE > y + FOOTER) break;
            graphics.drawString(font, line, x + LIST_X, effectsBottom, PaperKit.INK, false);
            effectsBottom += LINE;
        }
        // In manga mode only the server sees the vessel, so the corpse alone can promise nothing here.
        boolean manga = rotp.addons.d4c.api.D4CLoveTrainVessel.mangaMode();
        boolean ready = !manga && figure.loveTrainReady(
                D4CPhase2BService.hasCorpseItem(player, D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        PaperKit.glyph(graphics, manga ? PaperKit.Glyph.ARROW : ready ? PaperKit.Glyph.CHECK : PaperKit.Glyph.LOCK,
                x, y + FOOTER, ready ? PaperKit.ON : PaperKit.INK_FAINT);
        graphics.drawString(font, Component.translatable("rotp_d4c.ability.love_train"), x + 12, y + FOOTER,
                ready ? PaperKit.INK : PaperKit.INK_SOFT, false);
    }

    private void drawInventory(GuiGraphics graphics, Font font, Player player, int mouseX, int mouseY) {
        int left = figureX + PACK_X;
        int top = figureY + PACK_Y;
        int size = D4CCorpseFigure.PIP;
        int step = D4CCorpseFigure.PACK_STEP;
        int columns = D4CCorpseFigure.PACK_COLUMNS;
        int pointed = figure.packCell(mouseX - left, mouseY - top);
        graphics.drawString(font, Component.translatable("container.inventory"), left, figureY, PaperKit.INK_SOFT, false);
        for (int cell = 0; cell < figure.carried.size(); cell++) {
            var carried = figure.carried.get(cell);
            int x = left + cell % columns * step;
            int y = top + cell / columns * step;
            graphics.fill(x, y, x + size, y + size, cell == pointed ? PaperKit.ACCENT_FILL : PaperKit.PAPER_LIGHT);
            graphics.renderOutline(x, y, size, size, PaperKit.LINE);
            graphics.renderItem(player.getInventory().items.get(carried.slot()), x + 1, y + 1);
            if (carried.equals(figure.selectedStack())) {
                graphics.renderOutline(x - 1, y - 1, size + 2, size + 2, PaperKit.ACCENT);
            }
        }
    }

    int hoverTarget(int mouseX, int mouseY) {
        if (mouseY < figureY) return HEADER_HINT;
        if (figure.companionId == null) {
            if (mouseY >= figureY + FOOTER - TITLE) return LOVE_TRAIN_HINT;
            if (mouseX >= figureX - 1 + LIST_X && mouseY < effectsBottom) return EFFECTS_HINT;
        }
        else {
            int cell = figure.packCell(mouseX - figureX - PACK_X, mouseY - figureY - PACK_Y);
            if (cell >= 0) return D4CCorpseFigure.count() + cell;
        }
        return D4CCorpseFigure.at(mouseX - figureX, mouseY - figureY);
    }

    public List<Component> hover(int mouseX, int mouseY) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return List.of();
        int target = hoverTarget(mouseX, mouseY);
        if (target >= D4CCorpseFigure.count()) {
            var carried = figure.carried.get(target - D4CCorpseFigure.count());
            return describe(player.getInventory().items.get(carried.slot()));
        }
        if (target >= 0) return describe(D4CSaintCorpse.parts().get(target));
        if (target == HEADER_HINT) {
            if (figure.companionId != null) return List.of(title);
            List<Component> lines = describe(D4CAddon.COMPLETE_SAINT_CORPSE.get());
            lines.add(loveTrainHint());
            return lines;
        }
        if (target == LOVE_TRAIN_HINT) return List.of(loveTrainHint());
        if (target == EFFECTS_HINT) {
            List<Component> all = new ArrayList<>();
            all.add(Component.translatable("effect.rotp_d4c.saints_corpse.parts"));
            all.addAll(plain(D4CCorpseEffectClient.partLines(player.getActiveEffects())));
            return all;
        }
        return List.of();
    }

    private static Component loveTrainHint() {
        if (rotp.addons.d4c.api.D4CLoveTrainVessel.mangaMode()) {
            return Component.translatable("message.rotp_d4c.love_train_manga.needs_vessel");
        }
        return Component.translatable("item.rotp_d4c.complete_saint_corpse.tooltip.love_train",
                Component.translatable("rotp_d4c.ability.love_train"));
    }

    // A carried stack keeps what the stack itself says: its own name and an eye's sealed Stand.
    private static List<Component> describe(net.minecraft.world.item.ItemStack stack) {
        List<Component> lines = describe(stack.getItem());
        lines.set(0, stack.getHoverName());
        var sealed = stack.get(D4CSaintCorpse.SEALED_STAND.get());
        if (D4CSaintCorpse.isEye(stack.getItem()) && sealed != null && sealed.isValid()) {
            lines.add(Component.translatable(stack.getItem().getDescriptionId() + ".sealed",
                    sealed.getInstance().getStandName(true)).withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
            lines.add(Component.translatable("item.rotp_d4c.saint_corpse.release_hint")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        return lines;
    }

    // the item's name, then what it does, where its own tooltip says so
    private static List<Component> describe(Item item) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(item.getDescriptionId()));
        String effect = Language.getInstance().getOrDefault(item.getDescriptionId() + ".tooltip.effect", "");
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
}
