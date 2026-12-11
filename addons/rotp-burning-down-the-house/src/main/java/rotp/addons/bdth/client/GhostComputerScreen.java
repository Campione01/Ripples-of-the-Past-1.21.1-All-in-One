package rotp.addons.bdth.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.network.BdthPayloads;

public class GhostComputerScreen extends Screen {
    private static final int PANEL_WIDTH = 260;
    private static final int PANEL_HEIGHT = 150;
    private static final int TEXT_COLOR = 8382680;
    private static final int MAX_LINES = GhostComputerService.MAX_LINES;
    private EditBox input;
    private final List<FormattedCharSequence> log = new ArrayList<>();

    public GhostComputerScreen() {
        super(Component.translatable("screen.burningdownthehouse.computer"));
    }

    @Override
    protected void init() {
        super.init();
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        String typed = input != null ? input.getValue() : "";
        input = new EditBox(font, left + 8, top + PANEL_HEIGHT - 20, 244, 12, Component.empty());
        input.setMaxLength(GhostComputerService.MAX_QUERY_LENGTH);
        input.setBordered(false);
        input.setTextColor(TEXT_COLOR);
        input.setValue(typed);
        addWidget(input);
        setInitialFocus(input);
        if (log.isEmpty()) {
            addResult(Collections.singletonList(Component.translatable("computer.burningdownthehouse.welcome")));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == 257 || key == 335) && input.isFocused()) {
            String query = input.getValue().trim();
            if (!query.isEmpty()) {
                addResult(Collections.singletonList(Component.literal("> " + query)));
                PacketDistributor.sendToServer(new BdthPayloads.ComputerQuery(query));
                input.setValue("");
            }
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    public void addResult(List<Component> lines) {
        for (Component line : lines) {
            log.addAll(font.split(line, 244));
        }
        while (log.size() > MAX_LINES) {
            log.remove(0);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // the 1.21 base draws the background first; the panel goes over it
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        graphics.fill(left - 2, top - 2, left + PANEL_WIDTH + 2, top + PANEL_HEIGHT + 2, -6310712);
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, -267972588);
        graphics.drawCenteredString(font, title, left + PANEL_WIDTH / 2, top + 4, TEXT_COLOR);
        int y = top + 18;
        for (FormattedCharSequence line : log) {
            graphics.drawString(font, line, left + 8, y, TEXT_COLOR, false);
            y += 9;
        }
        graphics.fill(left + 6, top + PANEL_HEIGHT - 23, left + PANEL_WIDTH - 6, top + PANEL_HEIGHT - 6, -15852252);
        input.render(graphics, mouseX, mouseY, partialTick);
    }
}
