package rotp.addons.maidinheaven.compat.tlm.client;

import java.util.Optional;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.task.MaidTaskConfigGui;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.MihPanelMenu;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;

/**
 * The job's page in TLM's task tab, laid out as TLM's own config page: a khaki title bar, her Stand and her owner's as
 * TLM's task rows with the Stands' heads, the switches as TLM setting rows, and the three actions as grey buttons along
 * the bottom (clicks go to the server as menu buttons). Nothing moves when the vessel row is not offered. Once Extract
 * or Return starts her Whitesnake's show the server closes the page so the show is seen; its refusal shows above the
 * buttons.
 */
public final class MihPanelScreen extends MaidTaskConfigGui<MihPanelMenu> {
    private static final String KEY = MaidInHeavenAddon.MOD_ID + ".panel.";
    private static final long CONFIRM_MS = 3000L;
    /** TLM's content card: leftPos + 80, topPos + 28, 176 x 137 (drawn by TLM's own main texture). */
    static final int CARD_X = 80;
    static final int CARD_Y = 28;
    static final int INNER_X = CARD_X + 6;
    static final int INNER_WIDTH = 164;
    static final int TITLE_Y = CARD_Y + 8;
    static final int TITLE_HEIGHT = 16;
    /** Her Stand and his, as TLM's task rows: a khaki icon cell with the Stand's head, then the row. */
    static final int STAND_Y = CARD_Y + 27;
    static final int STAND_ROW = 19;
    static final int FIGHT_Y = STAND_Y + 2 * STAND_ROW + 5;
    static final int VESSEL_Y = FIGHT_Y + MihToggleRow.HEIGHT;
    static final int BUTTON_Y = CARD_Y + 108;
    static final int BUTTON_HEIGHT = 20;
    static final int SIDE_BUTTON = 44;
    static final int MIDDLE_BUTTON = 68;
    static final int GAP = 4;
    static final int NOTICE_Y = BUTTON_Y - 12;
    static final int NOTICE_HEIGHT = 11;

    private MihButton extract;
    private MihButton backpack;
    private MihButton returnStand;
    private MihToggleRow fight;
    private MihToggleRow vessel;
    private long confirmUntil;

    public MihPanelScreen(MihPanelMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void initAdditionWidgets() {
        super.initAdditionWidgets();
        MihUi.listenForNotices();
        MihUi.clearNotice();
        int x = leftPos + INNER_X;
        fight = addRenderableWidget(new MihToggleRow(x, topPos + FIGHT_Y, INNER_WIDTH,
                Component.translatable(KEY + "fight"), menu::fight, () -> click(MihPanelMenu.TOGGLE_FIGHT)));
        vessel = addRenderableWidget(new MihToggleRow(x, topPos + VESSEL_Y, INNER_WIDTH,
                Component.translatable(KEY + "vessel"), menu::vesselAllowed, () -> click(MihPanelMenu.TOGGLE_VESSEL)));
        int y = topPos + BUTTON_Y;
        extract = addRenderableWidget(new MihButton(x, y, SIDE_BUTTON, BUTTON_HEIGHT,
                Component.translatable(KEY + "extract"), pressed -> ask(MihPanelMenu.EXTRACT)));
        backpack = addRenderableWidget(new MihButton(x + SIDE_BUTTON + GAP, y, MIDDLE_BUTTON, BUTTON_HEIGHT,
                backpackLabel(), pressed -> click(MihPanelMenu.OPEN_BACKPACK)));
        returnStand = addRenderableWidget(new MihButton(x + INNER_WIDTH - SIDE_BUTTON, y, SIDE_BUTTON,
                BUTTON_HEIGHT, Component.translatable(KEY + "return_whitesnake"), pressed -> {
                    long now = Util.getMillis();
                    if (now < confirmUntil) {
                        confirmUntil = 0L;
                        ask(MihPanelMenu.RETURN_STAND);
                    }
                    else {
                        confirmUntil = now + CONFIRM_MS;
                    }
                }));
        updateWidgets();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateWidgets();
    }

    /** An action that plays out in the world: the server closes the page as her show starts, or says why not. */
    private void ask(int button) {
        MihUi.clearNotice();
        click(button);
    }

    private void updateWidgets() {
        if (extract == null) {
            return;
        }
        boolean busy = menu.busy();
        boolean ownerHasStand = MihMaids.hasStand(minecraft.player);
        extract.active = !busy && ownerHasStand;
        extract.setTooltip(Tooltip.create(Component.translatable(busy ? MaidInHeavenAddon.MOD_ID + ".refuse.busy"
                : ownerHasStand ? KEY + "extract.tooltip" : MaidInHeavenAddon.MOD_ID + ".refuse.no_stand")));
        backpack.visible = TlmClientCompat.canShowBackpack();
        backpack.setMessage(backpackLabel());
        boolean herStand = MihMaids.hasStand(getMaid());
        returnStand.active = !busy && herStand;
        boolean confirming = Util.getMillis() < confirmUntil;
        returnStand.setConfirm(confirming && returnStand.active);
        returnStand.setMessage(Component.translatable(KEY + (confirming ? "return_whitesnake.confirm" : "return_whitesnake")));
        returnStand.setTooltip(Tooltip.create(Component.translatable(busy ? MaidInHeavenAddon.MOD_ID + ".refuse.busy"
                : herStand ? KEY + "return_whitesnake.tooltip" : MaidInHeavenAddon.MOD_ID + ".refuse.maid_no_stand")));
        fight.active = MihPageRules.fightUsable(TlmHooks.ready("maid-combat-target"), menu.mwpPresent());
        fight.setTooltip(menu.mwpPresent() ? null : Tooltip.create(Component.translatable(KEY + "fight.needs_mwp")));
        boolean offered = menu.vesselAvailable();
        vessel.visible = offered;
        vessel.active = offered;
        vessel.setTooltip(offered ? Tooltip.create(vesselTooltip(menu.vesselStage())) : null);
    }

    private Component backpackLabel() {
        return Component.translatable(KEY + "backpack", menu.discs());
    }

    /** What the switch allows, that switching it off ends nothing under way, and her stage while she is the vessel. */
    static Component vesselTooltip(int stage) {
        MutableComponent tooltip = Component.translatable(KEY + "vessel.tooltip")
                .append("\n").append(Component.translatable(KEY + "vessel.tooltip.rule").withStyle(ChatFormatting.GRAY));
        if (stage > 0) {
            tooltip.append("\n").append(Component.translatable(KEY + "vessel.stage", stage).withStyle(ChatFormatting.GRAY));
        }
        return tooltip;
    }

    private void click(int button) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        super.renderBg(graphics, partialTick, mouseX, mouseY);
        int x = leftPos + INNER_X;
        MihUi.sprite(graphics, MihUi.ROW, x, topPos + TITLE_Y, INNER_WIDTH, TITLE_HEIGHT);
        for (int row = 0; row < 2; row++) {
            int y = topPos + STAND_Y + row * STAND_ROW;
            MihUi.sprite(graphics, MihUi.ROW, x, y, STAND_ROW, STAND_ROW);
            MihUi.sprite(graphics, MihUi.ROW, x + STAND_ROW, y, INNER_WIDTH - STAND_ROW, STAND_ROW);
        }
    }

    @Override
    protected void renderAddition(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderAddition(graphics, mouseX, mouseY, partialTick);
        int x = leftPos + INNER_X;
        int titleY = topPos + TITLE_Y;
        MihUi.line(graphics, font, title, x + 4, titleY, x + INNER_WIDTH - 4, titleY + TITLE_HEIGHT, MihUi.TEXT_LIGHT,
                true, true);
        Optional<StandInstance> hers = MihMaids.standOf(getMaid());
        Optional<StandInstance> yours = MihMaids.standOf(minecraft.player);
        standRow(graphics, 0, Component.translatable(KEY + "her_stand"), hers.orElse(null), mouseX, mouseY);
        standRow(graphics, 1, Component.translatable(KEY + "your_stand"), yours.orElse(null), mouseX, mouseY);
        Component notice = MihPageRules.panelNotice(menu.refusal(), MihUi.notice());
        if (notice != null) {
            MihUi.line(graphics, font, notice, x, topPos + NOTICE_Y, x + INNER_WIDTH, topPos + NOTICE_Y + NOTICE_HEIGHT,
                    MihUi.TEXT_REFUSAL, false, true);
        }
    }

    /**
     * One Stand as a TLM task row: its head in the icon cell, whose it is at the left of the row and its name, plain
     * white (a skin's colour may not read on khaki), at the right; the full name under the mouse when the row cuts it.
     */
    private void standRow(GuiGraphics graphics, int row, Component caption, StandInstance stand, int mouseX, int mouseY) {
        int x = leftPos + INNER_X;
        int y = topPos + STAND_Y + row * STAND_ROW;
        MihUi.standHead(graphics, stand, x + 2, y + 2);
        int textY = y + (STAND_ROW - 9) / 2 + 1;
        int captionX = x + STAND_ROW + 5;
        graphics.drawString(font, caption, captionX, textY, MihUi.TEXT_ROW, false);
        Component name = MihUi.standName(stand, Component.translatable(KEY + "none"));
        int right = x + INNER_WIDTH - 5;
        int room = right - (captionX + font.width(caption) + 8);
        FormattedCharSequence shown = MihUi.clip(font, name, room);
        graphics.drawString(font, shown, right - font.width(shown), textY, MihUi.TEXT_LIGHT, true);
        if (stand != null && font.width(name) > room && mouseX >= x && mouseX < x + INNER_WIDTH && mouseY >= y
                && mouseY < y + STAND_ROW) {
            setTooltipForNextRenderPass(name);
        }
    }
}
