package rotp.core.client.ui.hamonkit;

import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import rotp.core.client.ui.utils.ScrollPaging;
import rotp.core.config.client.screen.PaperKit;

/**
 * A list of rows on the Hamon window's inside: the paper list's behaviour (the wheel that glides, the thumb to drag, a
 * click on the track for a page, Page Up and Down, Home and End) with the window's own scroll bar in the theme, and no
 * paper shade at its edges. Rows keep 6 from either side of the list; the bar takes its last 6.
 */
public abstract class HamonList<E extends ContainerObjectSelectionList.Entry<E>> extends PaperKit.PaperListBase<E> {
	/** The paper list's least thumb, which its clicks on the bar measure by. */
	private static final int MIN_THUMB = 18;

	private final Supplier<HamonTheme> theme;

	protected HamonList(Minecraft minecraft, int x, int y, int width, int height, int rowHeight, Supplier<HamonTheme> theme) {
		super(minecraft, x, y, width, height, rowHeight);
		this.theme = theme;
	}

	@Override
	protected void renderDecorations(GuiGraphics graphics, int mouseX, int mouseY) {
		int maxScroll = getMaxScroll();
		if (maxScroll <= 0) {
			return;
		}
		int thumb = Math.min(ScrollPaging.thumb(height, height, getMaxPosition(), MIN_THUMB), height - 4);
		int thumbY = getY() + ScrollPaging.thumbTop(height, thumb, getScrollAmount(), maxScroll);
		HamonWindow.scrollBar(graphics, theme.get(), getScrollbarPosition(), getY(), height, thumbY, thumb);
	}
}
