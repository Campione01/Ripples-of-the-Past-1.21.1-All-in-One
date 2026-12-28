package rotp.core.client.ui.hamonkit;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.config.client.screen.PaperKit;

/**
 * Draws the Hamon window kit in a theme: the 1.16 window nine-sliced to any size, its inside, left tabs, slots, the long
 * bar and the scroll bar. A screen draws the inside first, its content, then the frame, then the tabs and the title.
 */
public final class HamonWindow {
	/**
	 * How a slot looks: one that can be chosen, one that cannot, the chosen one in gold, and a locked one (not learned yet)
	 * with 1.16's padlock on the closed slot.
	 */
	public enum Slot {
		CLOSED(0, 0), OPEN(0, 26), CHOSEN(0, 52), LOCKED(52, 0);

		final int u;
		final int v;

		Slot(int u, int v) {
			this.u = u;
			this.v = v;
		}
	}

	/** The window's 8 x 8 marks (hamon_window.png at v 206): red, yellow (something new to see), green. */
	public enum Mark {
		RED(230), YELLOW(239), GREEN(248);

		final int u;

		Mark(int u) {
			this.u = u;
		}
	}

	private HamonWindow() {}

	private static void color(GuiGraphics graphics, int rgb) {
		graphics.setColor(HamonColors.red(rgb) / 255F, HamonColors.green(rgb) / 255F, HamonColors.blue(rgb) / 255F, 1F);
	}

	private static void white(GuiGraphics graphics) {
		graphics.setColor(1F, 1F, 1F, 1F);
	}

	/** The theme's tile repeated over the inside, from its top left corner. */
	public static void inside(GuiGraphics graphics, HamonTheme theme, Box inside) {
		inside(graphics, theme, inside, 0F);
	}

	/** The same tile under a page that scrolls: it moves with the page's {@code Scrolling.scrollOffset}. */
	public static void inside(GuiGraphics graphics, HamonTheme theme, Box inside, float scroll) {
		if (theme.spec.tinted()) {
			color(graphics, theme.spec.inside());
		}
		graphics.blit(theme.spec.tile(), inside.x(), inside.y(), 0F, -scroll, inside.width(), inside.height(),
				theme.tileWidth, theme.tileHeight);
		white(graphics);
	}

	/** The frame around a window of any size at least the borders' own. */
	public static void frame(GuiGraphics graphics, HamonTheme theme, Box window) {
		ResourceLocation texture = HamonKitTextures.window(theme);
		int x = window.x();
		int y = window.y();
		int w = window.width();
		int h = window.height();
		int sw = HamonLayout.SOURCE_WIDTH;
		int sh = HamonLayout.SOURCE_HEIGHT;
		int l = HamonLayout.BORDER_LEFT;
		int r = HamonLayout.BORDER_RIGHT;
		int t = HamonLayout.BORDER_TOP;
		int b = HamonLayout.BORDER_BOTTOM;
		RenderSystem.enableBlend();
		graphics.blit(texture, x, y, 0, 0, l, t);
		graphics.blit(texture, x + w - r, y, sw - r, 0, r, t);
		graphics.blit(texture, x, y + h - b, 0, sh - b, l, b);
		graphics.blit(texture, x + w - r, y + h - b, sw - r, sh - b, r, b);
		int midWidth = sw - l - r;
		for (int at = x + l; at < x + w - r; at += midWidth) {
			int segment = Math.min(midWidth, x + w - r - at);
			graphics.blit(texture, at, y, l, 0, segment, t);
			graphics.blit(texture, at, y + h - b, l, sh - b, segment, b);
		}
		int midHeight = sh - t - b;
		for (int at = y + t; at < y + h - b; at += midHeight) {
			int segment = Math.min(midHeight, y + h - b - at);
			graphics.blit(texture, x, at, 0, t, l, segment);
			graphics.blit(texture, x + w - r, at, sw - r, t, r, segment);
		}
		RenderSystem.disableBlend();
	}

	/** The title on the frame above the inside, in 1.16's grey, cut to fit. */
	public static void title(GuiGraphics graphics, Font font, Component title, Box window) {
		String text = PaperKit.oneLine(font, title.getString(), window.width() - 2 * HamonLayout.TITLE_X);
		graphics.drawString(font, text, window.x() + HamonLayout.TITLE_X, window.y() + HamonLayout.TITLE_Y,
				0xFF000000 | HamonTheme.TITLE, false);
	}

	/** A tab of screen_tabs.png in the frame's colour; {@code u} and {@code v} pick its kind and whether it is chosen. */
	public static void tab(GuiGraphics graphics, HamonTheme theme, int x, int y, int u, int v) {
		RenderSystem.enableBlend();
		graphics.blit(HamonKitTextures.tabs(theme), x, y, u, v, HamonLayout.TAB_LENGTH, HamonLayout.TAB_HEIGHT);
		RenderSystem.disableBlend();
	}

	/** The x of a left tab; its icon goes 10 right and 6 down of it. */
	public static int leftTabX(Box window) {
		return window.x() - HamonLayout.TAB_LENGTH + 4;
	}

	public static int leftTabY(Box window, int index) {
		return window.y() + HamonLayout.TAB_HEIGHT * index;
	}

	/** The left tab at {@code index} from the top: the first has its own corner, the chosen one joins the window. */
	public static void leftTab(GuiGraphics graphics, HamonTheme theme, Box window, int index, boolean chosen) {
		tab(graphics, theme, leftTabX(window), leftTabY(window, index), index > 0 ? HamonLayout.TAB_LENGTH : 0,
				2 * HamonLayout.TAB_LENGTH + (chosen ? HamonLayout.TAB_HEIGHT : 0));
	}

	public static boolean overLeftTab(Box window, int index, double mouseX, double mouseY) {
		int x = leftTabX(window);
		int y = leftTabY(window, index);
		return mouseX >= x && mouseX < window.x() && mouseY >= y && mouseY < y + HamonLayout.TAB_HEIGHT;
	}

	/** A slot of hamon_window_2.png: grey in the frame's colour (a locked one too, with its padlock), gold when chosen. */
	public static void slot(GuiGraphics graphics, HamonTheme theme, int x, int y, Slot slot) {
		RenderSystem.enableBlend();
		if (slot != Slot.CHOSEN) {
			color(graphics, theme.frame());
		}
		graphics.blit(HamonKitTextures.SLOTS, x, y, slot.u, slot.v, HamonLayout.SLOT, HamonLayout.SLOT);
		white(graphics);
		RenderSystem.disableBlend();
	}

	// vanilla's empty-slot icons are 0x555555, which the darker closed slot swallows
	static final Slot ITEM_FACE = Slot.OPEN;

	/** The light grey slot at {@link HamonLayout#ITEM_SLOT} square, made of its own corners: for an item with no air around it. */
	public static void itemSlot(GuiGraphics graphics, HamonTheme theme, int x, int y) {
		int half = HamonLayout.ITEM_SLOT / 2;
		int far = HamonLayout.SLOT - half;
		RenderSystem.enableBlend();
		color(graphics, theme.frame());
		for (int row = 0; row < 2; row++) {
			for (int column = 0; column < 2; column++) {
				graphics.blit(HamonKitTextures.SLOTS, x + column * half, y + row * half, ITEM_FACE.u + column * far,
						ITEM_FACE.v + row * far, half, half);
			}
		}
		white(graphics);
		RenderSystem.disableBlend();
	}

	public static void mark(GuiGraphics graphics, int x, int y, Mark mark) {
		RenderSystem.enableBlend();
		graphics.blit(HamonKitTextures.WINDOW, x, y, mark.u, HamonLayout.MARK_V, HamonLayout.MARK, HamonLayout.MARK);
		RenderSystem.disableBlend();
	}

	/**
	 * The ring of the slot under the mouse, in the theme's highlight. Draw it right after the slot and before what the slot
	 * holds: its translucent fill lights the slot behind a model, face or item and would wash one drawn under it.
	 */
	public static void slotHover(GuiGraphics graphics, HamonTheme theme, int x, int y) {
		slotRing(graphics, x, y, theme.spec.highlight());
	}

	/** The same ring in another colour (a slot asking to be confirmed), drawn at the same point. */
	public static void slotRing(GuiGraphics graphics, int x, int y, int rgb) {
		RenderSystem.enableBlend();
		color(graphics, rgb);
		graphics.blit(HamonKitTextures.SLOT_HOVER, x, y, 0F, 0F, HamonLayout.SLOT, HamonLayout.SLOT, HamonLayout.SLOT,
				HamonLayout.SLOT);
		white(graphics);
		RenderSystem.disableBlend();
	}

	/**
	 * The 1.16 long bar of {@code units} units ({@link HamonLayout#barLength}): {@code full} of it filled in the accent and
	 * {@code part} more in {@link HamonTheme#partFill}, the shares 0 to 1. Returns its length.
	 */
	public static int longBar(GuiGraphics graphics, HamonTheme theme, int x, int y, int units, float full, float part) {
		int length = HamonLayout.barLength(units);
		int interior = length - 2;
		int fullPixels = HamonLayout.fillPixels(length, full);
		int partPixels = Math.min(interior - fullPixels, HamonLayout.fillPixels(length, part));
		graphics.fill(x + 1, y + 1, x + 1 + interior, y + 1 + HamonLayout.FILL_HEIGHT, 0x46000000);
		RenderSystem.enableBlend();
		color(graphics, theme.spec.accent());
		fill(graphics, x + 1, y + 1, 0, 0, fullPixels, interior);
		color(graphics, theme.partFill());
		fill(graphics, x + 1, y + 1, HamonLayout.FILL_HEIGHT, fullPixels, fullPixels + partPixels, interior);
		white(graphics);
		ResourceLocation texture = HamonKitTextures.WINDOW;
		graphics.blit(texture, x, y, 0, HamonLayout.BAR_V, HamonLayout.BAR_CAP, HamonLayout.BAR_HEIGHT);
		int at = x + HamonLayout.BAR_CAP;
		for (int i = 0; i < units; i++) {
			int[] unit = HamonLayout.BAR_UNITS[i % 3];
			graphics.blit(texture, at, y, unit[0], HamonLayout.BAR_V, unit[1], HamonLayout.BAR_HEIGHT);
			at += unit[1];
		}
		graphics.blit(texture, at, y, HamonLayout.BAR_TAIL_U, HamonLayout.BAR_V, HamonLayout.BAR_TAIL,
				HamonLayout.BAR_HEIGHT);
		RenderSystem.disableBlend();
		return length;
	}

	/** Columns {@code from} to {@code to} of a fill strip stretched to {@code length}, drawn from {@code left}. */
	private static void fill(GuiGraphics graphics, int left, int y, int v, int from, int to, int length) {
		int x = from;
		while (x < to) {
			int column = HamonLayout.fillColumn(x, length);
			int end = x + 1;
			if (length > HamonLayout.FILL_WIDTH && column == 3) {
				while (end < to && HamonLayout.fillColumn(end, length) == 3) {
					end++;
				}
				graphics.blit(HamonKitTextures.BAR_FILL, left + x, y, end - x, HamonLayout.FILL_HEIGHT, column, v, 1,
						HamonLayout.FILL_HEIGHT, HamonLayout.FILL_WIDTH, 2 * HamonLayout.FILL_HEIGHT);
			}
			else {
				while (end < to && HamonLayout.fillColumn(end, length) == column + end - x) {
					end++;
				}
				graphics.blit(HamonKitTextures.BAR_FILL, left + x, y, end - x, HamonLayout.FILL_HEIGHT, column, v,
						end - x, HamonLayout.FILL_HEIGHT, HamonLayout.FILL_WIDTH, 2 * HamonLayout.FILL_HEIGHT);
			}
			x = end;
		}
	}

	/** A scroll bar {@link HamonLayout#SCROLL_BAR_WIDTH} wide: the theme's track and vanilla's thumb in the frame's colour. */
	public static void scrollBar(GuiGraphics graphics, HamonTheme theme, int x, int top, int track, int thumbY, int thumb) {
		graphics.fill(x, top, x + HamonLayout.SCROLL_BAR_WIDTH, top + track, 0xFF000000 | theme.track);
		RenderSystem.enableBlend();
		color(graphics, theme.frame());
		graphics.blitSprite(HamonKitTextures.SCROLLER, x, thumbY, HamonLayout.SCROLL_BAR_WIDTH, thumb);
		white(graphics);
		RenderSystem.disableBlend();
	}

	/** Text on the inside in one of the theme's colours, with a shadow only where the inside is dark. */
	public static int text(GuiGraphics graphics, Font font, HamonTheme theme, Component text, int x, int y, int rgb) {
		return graphics.drawString(font, text, x, y, 0xFF000000 | rgb, theme.shadow);
	}

	public static int text(GuiGraphics graphics, Font font, HamonTheme theme, FormattedCharSequence text, int x, int y,
			int rgb) {
		return graphics.drawString(font, text, x, y, 0xFF000000 | rgb, theme.shadow);
	}
}
