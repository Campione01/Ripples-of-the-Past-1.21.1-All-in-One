package rotp.core.client.ui.screen_jojomenu;

import java.util.List;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import rotp.core.client.ui.ClassicLook;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.core.JojoMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

public interface IJojoMenuScreen {
	public static final int DEFAULT_WIDTH = 230;
	public static final int DEFAULT_HEIGHT = 227;
	public static final ResourceLocation TABS_TEXTURE = JojoMod.resLoc("textures/gui/paper_style/screen_tabs.png");
	
	TabCategory getTabCategory();
	
	Tab getTab();
	
	default int getWindowX(Screen screen) { return (screen.width  - DEFAULT_WIDTH) / 2; }
	default int getWindowY(Screen screen) { return (screen.height - DEFAULT_HEIGHT) / 2; }
	default int getWindowWidth() { return DEFAULT_WIDTH; }
	default int getWindowHeight() { return DEFAULT_HEIGHT; }
	
	public static final int TAB_WIDTH = 28;
	public static final int TAB_LENGTH = 32;
	
	default boolean rightSideTabsEnabled() { return true; }

	default List<TabCategory> activeCategories() { return TabCategory.getActiveCategories(); }

	public default void renderTabs(GuiGraphics guiGraphics, Screen screen) {
		renderTabs(guiGraphics, screen, (tabX, tabY, texX, texY) -> BlitFloat.blit(guiGraphics.pose(), screen.getMinecraft(),
				TABS_TEXTURE, tabX, tabY, TAB_LENGTH, TAB_WIDTH, 0, texX, texY, TAB_LENGTH, TAB_WIDTH, 256, 256,
				BlitFloat.NO_TINT));
	}

	/** The same tabs on a Hamon window page: vanilla's tabs in the theme's frame colour (HamonWindow#tab). */
	public default void renderTabs(GuiGraphics guiGraphics, Screen screen, HamonTheme theme) {
		renderTabs(guiGraphics, screen, (tabX, tabY, texX, texY) -> HamonWindow.tab(guiGraphics, theme, tabX, tabY, texX, texY));
	}

	/** Draws one tab of the sheet: where, and its kind and state on the sheet. */
	@FunctionalInterface
	interface TabBlit {
		void blit(int tabX, int tabY, int texX, int texY);
	}

	private void renderTabs(GuiGraphics guiGraphics, Screen screen, TabBlit blit) {
		int x = getWindowX(screen);
		int y = getWindowY(screen);
		int width = getWindowWidth();
		TabCategory curCategory = getTabCategory();
		Tab curTab = getTab();

		int tabX = x - TAB_LENGTH + 4;
		int tabY = y;
		boolean firstTab = true;
		for (TabCategory category : activeCategories()) {
			int texX = firstTab ? 0 : TAB_LENGTH;
			int texY = TAB_LENGTH * 2 + (category == curCategory ? TAB_WIDTH : 0);
			blit.blit(tabX, tabY, texX, texY);
			category.renderIcon(guiGraphics, tabX + 10, tabY + 6);
			tabY += TAB_WIDTH;
			firstTab = false;
		}

		if (rightSideTabsEnabled()) {
			tabX = x + width - 4;
			tabY = y;
			firstTab = true;
			for (Tab tab : curCategory.getActiveTabs()) {
				int texX = TAB_LENGTH * 3 + (firstTab ? 0 : TAB_LENGTH);
				int texY = TAB_LENGTH * 2 + (tab == curTab ? TAB_WIDTH : 0);
				blit.blit(tabX, tabY, texX, texY);
				tab.renderIcon(guiGraphics, tabX + 6, tabY + 6);
				tabY += TAB_WIDTH;
				firstTab = false;
			}
		}
	}
	
	default void renderTabTooltip(GuiGraphics guiGraphics, Screen screen, int mouseX, int mouseY) {
		renderTabTooltip(guiGraphics, screen, mouseX, mouseY, true);
	}

	/** The tab tooltip of a Hamon window page (one drawn with the kit): vanilla's dark tooltip, as 1.16's. */
	default void renderHamonTabTooltip(GuiGraphics guiGraphics, Screen screen, int mouseX, int mouseY) {
		renderTabTooltip(guiGraphics, screen, mouseX, mouseY, false);
	}

	/** The tab's name and lines; on paper, or in vanilla's dark tooltip as a Hamon window page shows it. */
	default void renderTabTooltip(GuiGraphics guiGraphics, Screen screen, int mouseX, int mouseY, boolean paper) {
		IJojoMenuTab tab = getTabAt(mouseX, mouseY, screen);
		if (tab != null) {
			Component name = tab.getName();
			if (name != null) {
				// 1.16 HamonScreen: tab name, then the tab's extra lines; the official 0.4 paper one (the classic look) names the tab only
				Font font = screen.getMinecraft().font;
				List<Component> extraLines = paper && ClassicLook.on() ? List.of() : tab.getTooltipExtraLines();
				BiFunction<Component, Integer, List<FormattedCharSequence>> wrap = (text, width) -> CjkText.split(font, text, width);
				List<FormattedCharSequence> lines = paper
						? JojoMenuTabTooltips.lines(name, extraLines, wrap)
						: JojoMenuTabTooltips.vanillaLines(name, extraLines, wrap);
				screen.setTooltipForNextRenderPass(lines);
				if (paper) {
					TooltipParams.set(TooltipParams.paperStyle());
				}
//				guiGraphics.renderTooltip(_Screen.getFont(screen), name, mouseX, mouseY);
			}
		}
	}
	
	default boolean clickTab(double mouseX, double mouseY, int button, Screen screen) {
		if (button == 0) {
			IJojoMenuTab tabWidget = getTabAt(mouseX, mouseY, screen);
			if (tabWidget != null) {
				Tab tabToOpen = tabWidget.getTabToOpen();
				boolean playSound = tabToOpen != null && !JojoMenuTabs.isSameTabOpened(tabToOpen);
				if (tabWidget.onClick(screen.getMinecraft(), screen)) {
					if (playSound) {
						SoundManager handler = Minecraft.getInstance().getSoundManager();
						handler.play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
					}
					
					return true;
				}
			}
		}
		return false;
	}
	
	@Nullable
	default public IJojoMenuTab getTabAt(double mouseX, double mouseY, Screen screen) {
		int x = getWindowX(screen);
		int y = getWindowY(screen);
		int width = getWindowWidth();
		
		if (mouseY >= y) {
			if (mouseX < x && mouseX >= x - TAB_LENGTH) {
				int categoryIndex = (int) ((mouseY - y) / TAB_WIDTH);
				List<TabCategory> categories = activeCategories();
				if (categoryIndex < categories.size()) {
					return categories.get(categoryIndex);
				}
			}
			
			if (rightSideTabsEnabled()) {
				if (mouseX > x + width && mouseX <= x + width + TAB_LENGTH) {
					int tabIndex = (int) ((mouseY - y) / TAB_WIDTH);
					List<Tab> tabs = getTabCategory().getActiveTabs();
					if (tabIndex < tabs.size()) {
						return tabs.get(tabIndex);
					}
				}
			}
		}
		
		return null;
	}
	
}
