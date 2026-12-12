package rotp.core.client.ui.screen_jojomenu;

import java.util.List;

import org.lwjgl.glfw.GLFW;

import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * The choices of a birth slot or of its variant chevron, opened by a click under it (above it near the screen's foot):
 * each one picked directly. The one in force has a tick; one another slot holds is faded. The wheel, the paper bar and
 * the arrow keys move through a long list; Enter picks, Esc or a click elsewhere closes.
 */
final class BirthOrderMenu {
	static final int ROW = 12;
	private static final int PAD = 5;
	private static final int TICK = 11;

	record Item(Component label, boolean chosen, boolean available, Runnable pick) {}

	private List<Item> items = List.of();
	private boolean open;
	private int x;
	private int y;
	private int width;
	private int shown;
	private int first;
	private int cursor;
	private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
		@Override
		public double amount() {
			return first * ROW;
		}

		@Override
		public double max() {
			return Math.max(0, items.size() - shown) * ROW;
		}

		@Override
		public double viewport() {
			return shown * ROW;
		}

		@Override
		public void scrollTo(double to) {
			first = Mth.clamp((int) Math.round(to / ROW), 0, Math.max(0, items.size() - shown));
		}
	}, 8);

	boolean isOpen() {
		return open;
	}

	void close() {
		open = false;
	}

	/** Opens under the control from left to right at y {@code below}, or above {@code above} when that has more room. */
	void open(Font font, List<Item> items, int left, int minWidth, int above, int below, int screenWidth, int screenHeight) {
		if (items.isEmpty()) {
			return;
		}
		this.items = List.copyOf(items);
		int under = rowsFitting(screenHeight - 2 - below);
		int over = rowsFitting(above - 2);
		boolean downward = under >= Math.min(items.size(), 4) || under >= over;
		shown = Math.min(items.size(), Math.max(1, downward ? under : over));
		int widest = 0;
		for (Item item : items) {
			widest = Math.max(widest, font.width(item.label()));
		}
		boolean bar = shown < items.size();
		width = Math.max(minWidth, PAD * 2 + TICK + widest + (bar ? PaperKit.SCROLL_BAR_WIDTH + 2 : 0));
		width = Math.min(width, screenWidth - 4);
		x = Mth.clamp(left, 2, Math.max(2, screenWidth - 2 - width));
		int height = shown * ROW + PAD * 2;
		y = downward ? below : above - height;
		cursor = 0;
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).chosen()) {
				cursor = i;
			}
		}
		first = Mth.clamp(cursor - shown / 2, 0, items.size() - shown);
		int barX = x + width - PAD - PaperKit.SCROLL_BAR_WIDTH;
		grip.bar(barX, y + PAD, PaperKit.SCROLL_BAR_WIDTH, shown * ROW).area(x, y, x + width, y + height);
		open = true;
	}

	/** Rows of the menu that fit in this much height. */
	static int rowsFitting(int room) {
		return Math.max(0, (room - PAD * 2) / ROW);
	}

	private int height() {
		return shown * ROW + PAD * 2;
	}

	private boolean inside(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
	}

	private int rowAt(double mouseX, double mouseY) {
		int textRight = x + width - PAD - (shown < items.size() ? PaperKit.SCROLL_BAR_WIDTH + 2 : 0);
		if (mouseX < x + PAD || mouseX >= textRight || mouseY < y + PAD || mouseY >= y + PAD + shown * ROW) {
			return -1;
		}
		return first + (int) ((mouseY - y - PAD) / ROW);
	}

	void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		if (!open) {
			return;
		}
		graphics.pose().pushPose();
		graphics.pose().translate(0, 0, 400);
		graphics.blitSprite(PaperKit.WINDOW, x, y, width, height());
		int hovered = rowAt(mouseX, mouseY);
		boolean bar = shown < items.size();
		int room = width - PAD * 2 - TICK - (bar ? PaperKit.SCROLL_BAR_WIDTH + 2 : 0);
		for (int i = 0; i < shown; i++) {
			int index = first + i;
			Item item = items.get(index);
			int rowY = y + PAD + i * ROW;
			if (item.chosen()) {
				PaperKit.glyph(graphics, PaperKit.Glyph.CHECK, x + PAD, rowY + 1, PaperKit.INK);
			}
			int color = !item.available() ? PaperKit.INK_FAINT : index == hovered || index == cursor && hovered < 0
					? PaperKit.ACCENT : PaperKit.INK;
			String label = PaperKit.oneLine(font, item.label().getString(), room);
			PaperKit.text(graphics, font, Component.literal(label), x + PAD + TICK, rowY + 2, color);
		}
		if (bar) {
			PaperKit.scrollShadows(graphics, x + PAD, y + PAD, x + width - PAD, y + PAD + shown * ROW, first > 0,
					first + shown < items.size());
			grip.renderPaper(graphics, mouseX, mouseY);
		}
		graphics.pose().popPose();
	}

	/** While open the menu takes every click: a choice, its bar, or elsewhere to close it. */
	boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (!open) {
			return false;
		}
		if (grip.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		int row = rowAt(mouseX, mouseY);
		if (row >= 0 && row < items.size()) {
			if (items.get(row).available() && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				pick(row);
			}
			return true;
		}
		if (!inside(mouseX, mouseY)) {
			close();
		}
		return true;
	}

	boolean mouseScrolled(double scrollY) {
		if (!open) {
			return false;
		}
		first = Mth.clamp(first - (int) Math.signum(scrollY), 0, Math.max(0, items.size() - shown));
		return true;
	}

	boolean mouseDragged(double mouseY, int button) {
		return open && grip.mouseDragged(mouseY, button);
	}

	boolean mouseReleased(int button) {
		return open && grip.mouseReleased(button);
	}

	/** Up and Down move, Enter or Space picks, Esc closes; while open no other key reaches the window. */
	boolean keyPressed(int keyCode) {
		if (!open) {
			return false;
		}
		switch (keyCode) {
			case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_TAB -> close();
			case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> moveCursor(keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1);
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
				if (items.get(cursor).available()) {
					pick(cursor);
				}
			}
			default -> {
			}
		}
		return true;
	}

	private void moveCursor(int by) {
		cursor = nextAvailable(items.stream().map(Item::available).toList(), cursor, by);
		if (cursor < first) {
			first = cursor;
		}
		else if (cursor >= first + shown) {
			first = cursor - shown + 1;
		}
	}

	/** The next row a choice can be picked on, from {@code from} by {@code by}, wrapping; {@code from} when none. */
	static int nextAvailable(List<Boolean> available, int from, int by) {
		int size = available.size();
		for (int step = 1; step <= size; step++) {
			int index = Math.floorMod(from + step * by, size);
			if (available.get(index)) {
				return index;
			}
		}
		return from;
	}

	private void pick(int row) {
		close();
		items.get(row).pick().run();
	}
}
