package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.List;

import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.util.Mth;

/**
 * Buttons laid out taller than the room they have: they move under a fixed window, by the wheel, the paper scroll bar
 * at the window's right (dragged or clicked) and the paging keys; a button not wholly inside is hidden.
 */
final class FollowerScrollArea {
	/** The room the bar takes at the right of the buttons. */
	static final int BAR_ROOM = PaperKit.SCROLL_BAR_WIDTH + 2;
	private static final int STEP = PaperKit.CONTROL_HEIGHT + 2;

	private final List<AbstractWidget> widgets = new ArrayList<>();
	private final List<Integer> laidY = new ArrayList<>();
	private int left;
	private int top;
	private int right;
	private int bottom;
	private int content;
	private int amount;
	private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
		@Override
		public double amount() {
			return amount;
		}

		@Override
		public double max() {
			return FollowerScrollArea.this.max();
		}

		@Override
		public double viewport() {
			return bottom - top;
		}

		@Override
		public void scrollTo(double to) {
			amount = Mth.clamp((int) Math.round(to), 0, FollowerScrollArea.this.max());
			apply();
		}
	}, 8);

	/** Forgets the buttons of the last layout; the amount scrolled stays for the next one. */
	void clear() {
		widgets.clear();
		laidY.clear();
	}

	/** A button where the layout put it, before any scrolling. */
	void add(AbstractWidget widget) {
		widgets.add(widget);
		laidY.add(widget.getY());
	}

	/** The window the buttons show through, and how tall their layout is from its top. */
	void place(int left, int top, int right, int bottom, int content) {
		this.left = left;
		this.top = top;
		this.right = right;
		this.bottom = bottom;
		this.content = content;
		grip.bar(right + 2, top, PaperKit.SCROLL_BAR_WIDTH, bottom - top).area(left, top, right + BAR_ROOM, bottom);
		amount = Mth.clamp(amount, 0, max());
		apply();
	}

	int max() {
		return maxScroll(content, bottom - top);
	}

	static int maxScroll(int content, int window) {
		return Math.max(0, content - Math.max(0, window));
	}

	/** Whether a button from y, this tall, is wholly inside the window. */
	static boolean inside(int y, int height, int top, int bottom) {
		return y >= top && y + height <= bottom;
	}

	private void apply() {
		for (int i = 0; i < widgets.size(); i++) {
			AbstractWidget widget = widgets.get(i);
			widget.setY(laidY.get(i) - amount);
			widget.visible = inside(widget.getY(), widget.getHeight(), top, bottom);
		}
	}

	boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
		if (max() == 0 || !grip.over(mouseX, mouseY) || scrollY == 0) {
			return false;
		}
		amount = Mth.clamp(amount - (int) Math.signum(scrollY) * STEP, 0, max());
		apply();
		return true;
	}

	boolean mouseClicked(double mouseX, double mouseY, int button) {
		return grip.mouseClicked(mouseX, mouseY, button);
	}

	boolean mouseDragged(double mouseY, int button) {
		return grip.mouseDragged(mouseY, button);
	}

	boolean mouseReleased(int button) {
		return grip.mouseReleased(button);
	}

	/** For the paging keys (ScrollGrip#keyPressed). */
	ScrollGrip grip() {
		return grip;
	}

	void render(GuiGraphics graphics, int mouseX, int mouseY) {
		if (max() == 0) {
			return;
		}
		PaperKit.scrollShadows(graphics, left, top, right, bottom, amount > 0, amount < max());
		PaperKit.scrollBar(graphics, right + 2, top, bottom - top, grip.thumbY(), grip.thumb(),
				grip.held() || grip.overBar(mouseX, mouseY));
	}
}
