package rotp.core.client.ui.screen.follower;

import rotp.core.subsystems.creature.FollowerMenu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * A follower's own panel: its name and health above its backpack's slots (when it has one and its owner is near) and
 * his inventory. Drawn in flat colours; the follower panel's tabs (info, orders, settings) build on it.
 */
public class FollowerPanelScreen extends AbstractContainerScreen<FollowerMenu> {
	private static final int PANEL = 0xF0201A14;
	private static final int EDGE = 0xFF8A6D3B;
	private static final int SLOT = 0xFF3A3129;
	private static final int TEXT = 0xFFE8DCC2;

	public FollowerPanelScreen(FollowerMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		imageWidth = 176;
		imageHeight = 18 + menu.backpackSlots() / FollowerMenu.ROW * 18 + 14 + 76 + 6;
		inventoryLabelY = imageHeight - 94;
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		renderTooltip(graphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
		graphics.fill(leftPos - 1, topPos - 1, leftPos + imageWidth + 1, topPos + imageHeight + 1, EDGE);
		graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, PANEL);
		for (Slot slot : menu.slots) {
			int x = leftPos + slot.x;
			int y = topPos + slot.y;
			graphics.fill(x - 1, y - 1, x + 17, y + 17, SLOT);
		}
	}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
		graphics.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
		Entity creature = minecraft != null && minecraft.player != null ? menu.creature(minecraft.player) : null;
		if (creature instanceof LivingEntity living) {
			Component health = Component.literal(String.format("%.0f / %.0f", living.getHealth(), living.getMaxHealth()));
			graphics.drawString(font, health, imageWidth - 8 - font.width(health), titleLabelY, TEXT, false);
		}
		graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
	}
}
