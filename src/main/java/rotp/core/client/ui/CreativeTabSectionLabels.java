package rotp.core.client.ui;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;
import rotp.core.init.CreativeTabSections;
import rotp.core.init.CreativeTabSections.Header;
import rotp.core.init.SectionedCreativeTab;
import rotp.core.mixin.client.screen.CreativeScreenScrollAccessor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;

/** Draws each section's name on the empty row the tab left for it, in the colours of the creative window. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class CreativeTabSectionLabels {
	private static final int GRID_X = 8;
	private static final int GRID_Y = 17;
	private static final int CELL = 18;
	private static final int VISIBLE_ROWS = 5;
	private static final int WINDOW_GREY = 0xFFC6C6C6;
	private static final int LINE_GREY = 0xFF8B8B8B;
	private static final String STAND_DISCS = "jojo_ripples.creative_tab.stand_discs";
	static final ResourceLocation CLASSIC_STANDS = JojoMod.resLoc("textures/gui/classic/container/creative_stands.png");
	static final ResourceLocation CLASSIC_CLOTHES = JojoMod.resLoc("textures/gui/classic/container/creative_clothes.png");

	private CreativeTabSectionLabels() {}

	@SubscribeEvent
	public static void onForeground(ContainerScreenEvent.Render.Foreground event) {
		if (!(event.getContainerScreen() instanceof CreativeModeInventoryScreen screen)
				|| !(CreativeModeInventoryScreen.selectedTab instanceof SectionedCreativeTab tab)) {
			return;
		}
		GuiGraphics graphics = event.getGuiGraphics();
		int firstRow = CreativeTabSections.firstVisibleRow(
				((CreativeScreenScrollAccessor) screen).jojo_ripples$scrollOffs(), screen.getMenu().items.size());
		boolean classic = ClassicLook.on();
		for (Header<Component> header : tab.getHeaders()) {
			int row = header.row() - firstRow;
			if (row >= 0 && row < VISIBLE_ROWS) {
				int y = GRID_Y + row * CELL;
				int right = GRID_X + CreativeTabSections.ROW_LENGTH * CELL;
				if (classic) {
					// the official 0.4 band over the row, the name at its left
					BlitFloat.blit(graphics.pose(), Minecraft.getInstance(), classicBand(header.name()),
							GRID_X, y, right - GRID_X, CELL, 0, 0, 0, right - GRID_X, CELL, 256, 32, BlitFloat.NO_TINT);
					graphics.drawString(Minecraft.getInstance().font, header.name(), GRID_X, y + 5, tab.getLabelColor(), false);
					continue;
				}
				graphics.fill(GRID_X, y, right, y + CELL, WINDOW_GREY);
				graphics.fill(GRID_X, y + CELL - 2, right, y + CELL - 1, LINE_GREY);
				graphics.drawString(Minecraft.getInstance().font, header.name(), GRID_X + 1, y + 6, tab.getLabelColor(), false);
			}
		}
	}

	// the official tab draws the Stand discs on its own band, every other section on the clothes one
	static ResourceLocation classicBand(Component name) {
		return name.getContents() instanceof TranslatableContents contents && STAND_DISCS.equals(contents.getKey())
				? CLASSIC_STANDS : CLASSIC_CLOTHES;
	}
}
