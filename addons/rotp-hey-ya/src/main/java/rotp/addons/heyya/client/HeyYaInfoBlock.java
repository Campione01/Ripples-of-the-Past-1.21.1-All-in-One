package rotp.addons.heyya.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import rotp.addons.heyya.HeyYaConfig;
import rotp.addons.heyya.HeyYaMod;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Miracle Save on the JoJo menu's Stand info page: the health it leaves, its protection and its cooldown, as the server
 * runs them. The core's page takes it by its four methods (StandInfoBlocks, sent by IMC in HeyYaInfoClient).
 */
public final class HeyYaInfoBlock {
    private int lastX = Integer.MIN_VALUE;
    private int lastY;
    private int lastWidth;

    public boolean visible() {
        Player player = Minecraft.getInstance().player;
        if (player == null || !HeyYaConfig.SPEC.isLoaded()) {
            return false;
        }
        StandPower power = StandPower.get(player);
        return power != null && power.getPowerType() == HeyYaMod.HEY_YA.get();
    }

    public int height(int width) {
        return HeyYaInfoRows.height();
    }

    public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY) {
        lastX = x;
        lastY = y;
        lastWidth = width;
        String title = Component.translatable(HeyYaInfoRows.TITLE_KEY).getString();
        graphics.drawString(font, PaperKit.oneLine(font, title, width), x, y, PaperKit.INK, false);
        int rowY = y + HeyYaInfoRows.TITLE_HEIGHT;
        for (HeyYaInfoRows.Row row : rows()) {
            String value = value(row);
            int valueWidth = font.width(value);
            graphics.drawString(font, value, x + width - valueWidth, rowY, PaperKit.INK, false);
            String label = Component.translatable(row.labelKey()).getString();
            graphics.drawString(font, PaperKit.oneLine(font, label, width - valueWidth - 4), x, rowY, PaperKit.INK_SOFT,
                    false);
            rowY += HeyYaInfoRows.LINE_HEIGHT;
        }
    }

    /** The whole name of the row under the pointer, where its value left the name too little room. */
    public List<Component> hover(int mouseX, int mouseY) {
        if (lastX == Integer.MIN_VALUE || mouseX < lastX || mouseX >= lastX + lastWidth) {
            return List.of();
        }
        int row = HeyYaInfoRows.rowAt(mouseY - lastY);
        if (row < 0) {
            return List.of();
        }
        HeyYaInfoRows.Row shown = rows().get(row);
        Component name = Component.translatable(shown.labelKey());
        Font font = Minecraft.getInstance().font;
        return font.width(name) > lastWidth - font.width(value(shown)) - 4 ? List.of(name) : List.of();
    }

    private static String value(HeyYaInfoRows.Row row) {
        return row.seconds() ? Component.translatable(HeyYaInfoRows.SECONDS_KEY, row.value()).getString() : row.value();
    }

    private static List<HeyYaInfoRows.Row> rows() {
        return HeyYaInfoRows.rows(HeyYaConfig.HEALTH_PERCENT.get(), HeyYaConfig.INVULNERABILITY_TICKS.get(),
                HeyYaConfig.COOLDOWN_TICKS.get());
    }
}
