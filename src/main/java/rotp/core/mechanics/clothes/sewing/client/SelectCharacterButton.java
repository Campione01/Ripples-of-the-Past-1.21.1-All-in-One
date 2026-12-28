package rotp.core.mechanics.clothes.sewing.client;

import rotp.core.client.ui.screen_widgets.FilterList;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.itemdata.ClothesSet;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;

public class SelectCharacterButton implements FilterList.Entry {
	final SewingMachineScreen screen;
	final ClothesCharacterUIEntry character;
	public int x;
	public int y;
	public boolean isVisible = true;
	private Holder<ClothesSet> iconSet;
	private ItemStack icon = ItemStack.EMPTY;

	public SelectCharacterButton(SewingMachineScreen screen, ClothesCharacterUIEntry character) {
		this.screen = screen;
		this.character = character;
	}

	@Override
	public void setY(int y) {
		this.y = y;
	}

	@Override
	public void addY(int addY) {
		this.y += addY;
	}

	@Override
	public void setVisible(boolean isVisible) {
		this.isVisible = isVisible;
	}

	@Override
	public void render(GuiGraphics guiGraphics, Minecraft mc, int mouseX, int mouseY, float partialTick) {
		if (isVisible) {
			PoseStack poseStack = guiGraphics.pose();
			int texX = 0;
			if (this.character.getCharacter().value() == screen.getSettings().getSelectedCharacter()) {
				texX += 18;
			}
			else if (isMouseOver(mouseX, mouseY)) {
				texX += 36;
			}
			BlitFloat.blit(poseStack, mc, SewingMachineScreen.TEXTURE,
					x, y, 18, 18, 0,
					texX, 276, 18, 18, 512, 512,
					BlitFloat.NO_TINT);
			guiGraphics.renderItem(icon(), x + 1, y + 1);
		}
	}

	// the cell shows the character by an outfit piece: of the set chosen for it, else of its first
	private ItemStack icon() {
		Holder<ClothesSet> set = character.getSelectedSet() != null ? character.getSelectedSet()
				: character.allClothesSets.isEmpty() ? null : character.allClothesSets.get(0);
		if (set != iconSet) {
			iconSet = set;
			icon = set != null ? ModItems.CLOTHES_BASE_ITEM.get().showcasePiece(set) : ItemStack.EMPTY;
		}
		return icon;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int buttonId) {
		if (isMouseOver((int) mouseX, (int) mouseY)) {
			screen.getSettings().selectSet(screen, character.getSelectedSet());
		}
		return false;
	}

	public boolean isMouseOver(int mouseX, int mouseY) {
		return mouseX > x && mouseX <= x + 18 && mouseY > y && mouseY <= y + 18;
	}

}
