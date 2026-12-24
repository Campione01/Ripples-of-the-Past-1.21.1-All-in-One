package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.compat.v1_21_4.GuiScissor;

/**
 * The official ROTP 1.21.1 settings screen's widgets, which the classic look draws with: ScrolleableButtonList and its rows,
 * the text lines of ConfigGuiHelper, ScrollingStringButton, ButtonWithImage and ButtonDecoration (StandoByte, 47ca1ce1).
 */
final class ClassicWidgets {
	enum Align { LEFT, CENTER, RIGHT }

	static final int GRAY = 0xFFC0C0C0;
	static final int WHITE = 0xFFFFFF;

	private ClassicWidgets() {}

	private record Placed(Renderable renderable, LayoutElement element, int x, int y) {
		static <T extends Renderable & LayoutElement> Placed of(T thing, int x, int y) {
			return new Placed(thing, thing, x, y);
		}

		void render(GuiGraphics graphics, int left, int top, int mouseX, int mouseY, float partialTick) {
			element.setPosition(left + x, top + y);
			renderable.render(graphics, mouseX, mouseY, partialTick);
		}
	}

	/** ScrolleableButtonList: the rows' widgets at offsets from the row's left, and pieces drawn across rows. */
	static final class ButtonList extends ContainerObjectSelectionList<Row> {
		private final List<Placed> alwaysRender = new ArrayList<>();

		ButtonList(Minecraft minecraft, int x, int y, int width, int height, int itemHeight) {
			super(minecraft, width, height, y, itemHeight);
			setX(x);
		}

		@Override
		protected int getScrollbarPosition() {
			return getX() + getRowWidth() - 6;
		}

		@Override
		public int getRowWidth() {
			return width;
		}

		@Override
		public int addEntry(Row row) {
			return super.addEntry(row);
		}

		/** A piece that spans more than one row, as the Stand stats hexagon. */
		<T extends Renderable & LayoutElement> void addAlwaysRendered(T piece, int xOffset, int yOffset) {
			alwaysRender.add(Placed.of(piece, xOffset, yOffset));
		}

		@Override
		protected void renderListItems(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			int left = getRowLeft();
			int top = getY() + 4 - (int) getScrollAmount() + headerHeight;
			for (Placed placed : alwaysRender) {
				placed.render(graphics, left, top, mouseX, mouseY, partialTick);
			}
			super.renderListItems(graphics, mouseX, mouseY, partialTick);
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			if (isMouseOver(mouseX, mouseY)) {
				Row row = getEntryAtPosition(mouseX, mouseY);
				if (row != null && row.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
					return true;
				}
			}
			return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		}
	}

	/** EntryWithButtons. */
	static final class Row extends ContainerObjectSelectionList.Entry<Row> {
		private final List<AbstractWidget> children = new ArrayList<>();
		private final List<Placed> pieces = new ArrayList<>();

		<T extends Renderable & LayoutElement> Row addPiece(T piece, int xOffset, int yOffset) {
			pieces.add(Placed.of(piece, xOffset, yOffset));
			return this;
		}

		Row add(AbstractWidget widget, int xOffset, int yOffset) {
			children.add(widget);
			return addPiece(widget, xOffset, yOffset);
		}

		int size() {
			return children.size();
		}

		@Override
		public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
				int mouseX, int mouseY, boolean hovering, float partialTick) {
			for (Placed piece : pieces) {
				piece.render(graphics, left, top, mouseX, mouseY, partialTick);
			}
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return children;
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return children;
		}
	}

	/** Renderable2: a thing a row places that is no widget. */
	abstract static class Piece implements Renderable, LayoutElement {
		protected int x;
		protected int y;
		protected int width;
		protected int height;

		Piece(int width, int height) {
			this.width = width;
			this.height = height;
		}

		@Override public void setX(int x) { this.x = x; }
		@Override public void setY(int y) { this.y = y; }
		@Override public int getX() { return x; }
		@Override public int getY() { return y; }
		@Override public int getWidth() { return width; }
		@Override public int getHeight() { return height; }
		@Override public void visitWidgets(Consumer<AbstractWidget> consumer) {}
	}

	/** ConfigGuiHelper.TextLine: a line of text, with what it shows under the pointer. */
	static class TextLine extends Piece {
		final Component line;
		final Align align;
		final int color;

		TextLine(Component line, Align align, int color) {
			super(0, 0);
			this.line = line;
			this.align = align;
			this.color = color;
		}

		@Override
		public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			Font font = Minecraft.getInstance().font;
			int width = font.width(line);
			int x0 = switch (align) {
				case LEFT -> x;
				case RIGHT -> x - width;
				case CENTER -> x - width / 2;
			};
			graphics.drawString(font, line, x0, y, color);
			if (mouseX >= x0 && mouseX <= x0 + width && mouseY >= y && mouseY <= y + font.lineHeight) {
				Screen screen = Minecraft.getInstance().screen;
				if (screen != null) {
					renderTooltip(screen);
				}
			}
		}

		protected void renderTooltip(Screen screen) {}
	}

	/** ScrollingStringButton: the whole text while hovered, else a text too long scrolls, timed from the screen's opening. */
	static class ScrollingButton extends Button {
		private static long openedAt;
		private Align align = Align.LEFT;

		ScrollingButton(int x, int y, int width, int height, Component message, Button.OnPress onPress) {
			super(Button.builder(message, onPress).bounds(x, y, width, height));
		}

		static void onScreenOpened() {
			openedAt = Util.getMillis();
		}

		ScrollingButton setAlign(Align align) {
			this.align = align;
			return this;
		}

		/** Whether the text is wider than the button leaves it, with {@code margin} pixels kept free on either side. */
		final boolean cutsText(Font font, int margin) {
			return font.width(getMessage()) > getWidth() - 2 * margin;
		}

		@Override
		protected void renderScrollingString(GuiGraphics graphics, Font font, int width, int color) {
			int x0 = getX() + width;
			int x1 = getX() + getWidth() - width;
			int y0 = getY();
			int y1 = getY() + getHeight();
			Component text = getMessage();
			int textWidth = font.width(text);
			int y = (y0 + y1 - 9) / 2 + 1;
			if (cutsText(font, width) && isHovered()) {
				switch (align) {
					case LEFT -> graphics.drawString(font, text, x0, y, color);
					case CENTER -> graphics.drawString(font, text, (x0 + x1 - textWidth) / 2, y, color);
					case RIGHT -> graphics.drawString(font, text, x1 - textWidth, y, color);
				}
			}
			else {
				scrollingString(graphics, font, text, x0, y0, x1, y1, color);
			}
		}

		private static void scrollingString(GuiGraphics graphics, Font font, Component text, int minX, int minY, int maxX, int maxY, int color) {
			int textWidth = font.width(text);
			int y = (minY + maxY - 9) / 2 + 1;
			int maxWidth = maxX - minX;
			if (textWidth > maxWidth) {
				int over = textWidth - maxWidth;
				double seconds = (double) (Util.getMillis() - openedAt) / 1000.0;
				double period = Math.max((double) over * 0.5, 3.0);
				double phase = 1 - (Math.sin((Math.PI / 2) * Math.cos((Math.PI * 2) * seconds / period)) / 2.0 + 0.5);
				double shift = Mth.lerp(phase, 0.0, (double) over);
				GuiScissor.enableScissor(graphics, minX, minY, maxX, maxY);
				graphics.drawString(font, text, minX - (int) shift, y, color, true);
				graphics.disableScissor();
			}
			else {
				int x = Mth.clamp((minX + maxX) / 2, minX + textWidth / 2, maxX - textWidth / 2) - textWidth / 2;
				graphics.drawString(font, text, x, y, color, true);
			}
		}
	}

	/** ButtonDecoration: an icon, an item or a short text in the middle of a button. */
	static final class Decoration {
		private final @Nullable GuiIcon icon;
		private final @Nullable ItemStack item;
		private final @Nullable Component text;

		private Decoration(@Nullable GuiIcon icon, @Nullable ItemStack item, @Nullable Component text) {
			this.icon = icon;
			this.item = item;
			this.text = text;
		}

		static Decoration icon(GuiIcon icon) {
			return new Decoration(icon, null, null);
		}

		static Decoration item(ItemStack item) {
			return new Decoration(null, item, null);
		}

		/** A short text in the button's own text colour, with its shadow. */
		static Decoration text(Component text) {
			return new Decoration(null, null, text);
		}

		void render(AbstractWidget button, GuiGraphics graphics) {
			if (icon != null) {
				float iconX = button.getX() + (button.getWidth() - icon.width) / 2;
				float iconY = button.getY() + (button.getHeight() - icon.height) / 2;
				icon.render(graphics.pose(), iconX, iconY);
			}
			else if (item != null) {
				int itemX = button.getX() + (button.getWidth() - 16) / 2;
				int itemY = button.getY() + (button.getHeight() - 16) / 2;
				graphics.renderItem(item, itemX, itemY);
				graphics.renderItemDecorations(Minecraft.getInstance().font, item, itemX, itemY);
			}
			else if (text != null) {
				graphics.drawCenteredString(Minecraft.getInstance().font, text, button.getX() + button.getWidth() / 2,
						button.getY() + (button.getHeight() - 8) / 2, button.getFGColor() | 0xFF000000);
			}
		}
	}

	/** ButtonWithImage: a sprite and a decoration, no text. */
	static class ImageButton extends Button {
		final @Nullable Decoration icon;

		ImageButton(int x, int y, int width, int height, @Nullable Decoration icon, Button.OnPress onPress, Tooltip tooltip, Component message) {
			super(Button.builder(message, onPress).bounds(x, y, width, height).tooltip(tooltip));
			this.icon = icon;
		}

		@Override
		public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
			RenderSystem.enableBlend();
			RenderSystem.enableDepthTest();
			graphics.blitSprite(pickSprite(), getX(), getY(), getWidth(), getHeight());
			graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
			if (icon != null) {
				icon.render(this, graphics);
			}
		}

		protected ResourceLocation pickSprite() {
			return sprites().get(active, isHoveredOrFocused());
		}

		protected WidgetSprites sprites() {
			return SPRITES;
		}

		@Override
		public void renderString(GuiGraphics graphics, Font font, int color) {}
	}
}
