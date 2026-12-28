package rotp.core.client.ui.utils;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.config.client.screen.PaperKit;

/**
 * The hand of a scroll bar the screen draws itself: the thumb can be dragged, a click on the track turns a page, and Page Up,
 * Page Down, Home and End move the list under the mouse. The bar is placed each frame where it is drawn; the screen forwards
 * its mouse and key events. A thin bar is easier to hit: two pixels either side of it count.
 */
public final class ScrollGrip {
	private static final int HIT_MARGIN = 2;

	/** What the bar scrolls: amounts from 0 (the top) to {@link #max()}. */
	public interface Target {
		double amount();

		double max();

		double viewport();

		void scrollTo(double amount);
	}

	/** A {@link Scrolling}, whose offset runs from 0 down to minus its maximum. */
	public static Target of(Scrolling scrolling) {
		return new Target() {
			@Override
			public double amount() {
				return -scrolling.scrollOffset;
			}

			@Override
			public double max() {
				return scrolling.getMaxScrollOffset();
			}

			@Override
			public double viewport() {
				return scrolling.uiHeight;
			}

			@Override
			public void scrollTo(double amount) {
				scrolling.setScrollOffset((float) -amount);
			}
		};
	}

	private final Target target;
	private final int minThumb;
	private int barX;
	private int barY;
	private int barWidth;
	private int track;
	private int areaLeft;
	private int areaTop;
	private int areaRight;
	private int areaBottom;
	private boolean held;
	private double heldY;
	private double heldAmount;

	/** {@code minThumb} as the bar is drawn. A page is what is in sight ({@link Target#viewport()}). */
	public ScrollGrip(Target target, int minThumb) {
		this.target = target;
		this.minThumb = minThumb;
	}

	public ScrollGrip(Scrolling scrolling, int minThumb) {
		this(of(scrolling), minThumb);
	}

	/** The bar as it is drawn, its track {@code height} tall. */
	public ScrollGrip bar(int x, int y, int width, int height) {
		barX = x;
		barY = y;
		barWidth = width;
		track = height;
		return this;
	}

	/** The scrolled content, where the paging keys reach this bar while the mouse is over it. */
	public ScrollGrip area(int left, int top, int right, int bottom) {
		areaLeft = left;
		areaTop = top;
		areaRight = right;
		areaBottom = bottom;
		return this;
	}

	public boolean scrolls() {
		return target.max() > 0 && track > 0;
	}

	public int thumb() {
		return ScrollPaging.thumb(track, target.viewport(), target.max() + target.viewport(), minThumb);
	}

	public int thumbY() {
		return barY + ScrollPaging.thumbTop(track, thumb(), target.amount(), target.max());
	}

	public boolean held() {
		return held;
	}

	public boolean overBar(double mouseX, double mouseY) {
		return mouseX >= barX - HIT_MARGIN && mouseX < barX + barWidth + HIT_MARGIN && mouseY >= barY && mouseY < barY + track;
	}

	public boolean over(double mouseX, double mouseY) {
		return overBar(mouseX, mouseY)
				|| mouseX >= areaLeft && mouseX < areaRight && mouseY >= areaTop && mouseY < areaBottom;
	}

	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button != 0 || !scrolls() || !overBar(mouseX, mouseY)) {
			return false;
		}
		int thumb = thumb();
		double page = ScrollPaging.page(target.viewport());
		double to = ScrollPaging.trackClick(mouseY - barY, thumbY() - barY, thumb, target.amount(), target.max(), page);
		if (Double.isNaN(to)) {
			held = true;
			heldY = mouseY;
			heldAmount = target.amount();
		}
		else {
			target.scrollTo(to);
		}
		return true;
	}

	public boolean mouseDragged(double mouseY, int button) {
		if (!held || button != 0) {
			return false;
		}
		target.scrollTo(ScrollPaging.drag(heldAmount, mouseY - heldY, track, thumb(), target.max()));
		return true;
	}

	public boolean mouseReleased(int button) {
		if (held && button == 0) {
			held = false;
			return true;
		}
		return false;
	}

	/** A paging key for this bar; Home and End only when no text field has the keys. */
	public boolean pageKey(int key, boolean homeAndEnd) {
		if (!scrolls()) {
			return false;
		}
		double to = ScrollPaging.keyTarget(key, target.amount(), target.max(), ScrollPaging.page(target.viewport()), homeAndEnd);
		if (Double.isNaN(to)) {
			return false;
		}
		target.scrollTo(to);
		return true;
	}

	/**
	 * A paging key for the bar under the mouse, else for {@code main} (the screen's own list), never one that does not
	 * scroll. A screen with one list passes it alone.
	 */
	public static boolean keyPressed(int key, @Nullable ScrollGrip main, ScrollGrip... others) {
		if (!ScrollPaging.isPagingKey(key)) {
			return false;
		}
		double[] mouse = mouse();
		for (ScrollGrip grip : others) {
			if (grip != null && grip.scrolls() && grip.over(mouse[0], mouse[1])) {
				return grip.pageKey(key, true);
			}
		}
		return main != null && main.pageKey(key, true);
	}

	public static boolean clicked(double mouseX, double mouseY, int button, ScrollGrip... grips) {
		for (ScrollGrip grip : grips) {
			if (grip != null && grip.mouseClicked(mouseX, mouseY, button)) {
				return true;
			}
		}
		return false;
	}

	public static boolean dragged(double mouseY, int button, ScrollGrip... grips) {
		for (ScrollGrip grip : grips) {
			if (grip != null && grip.mouseDragged(mouseY, button)) {
				return true;
			}
		}
		return false;
	}

	public static boolean released(int button, ScrollGrip... grips) {
		boolean any = false;
		for (ScrollGrip grip : grips) {
			if (grip != null && grip.mouseReleased(button)) {
				any = true;
			}
		}
		return any;
	}

	/** The mouse in GUI pixels, for keys, which come without it. */
	private static double[] mouse() {
		Minecraft minecraft = Minecraft.getInstance();
		var window = minecraft.getWindow();
		return new double[] {
				minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / Math.max(1, window.getScreenWidth()),
				minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / Math.max(1, window.getScreenHeight()) };
	}

	/**
	 * The core's paper bar, as the settings screen's lists draw it ({@link PaperKit#scrollBar}); the bar should be placed
	 * {@link PaperKit#SCROLL_BAR_WIDTH} wide.
	 */
	public void renderPaper(GuiGraphics graphics, int mouseX, int mouseY) {
		if (!scrolls()) {
			return;
		}
		PaperKit.scrollBar(graphics, barX, barY, track, thumbY(), thumb(), held || overBar(mouseX, mouseY));
	}

	/** The Hamon window's bar in {@code theme}; the bar should be placed {@link HamonLayout#SCROLL_BAR_WIDTH} wide. */
	public void renderHamon(GuiGraphics graphics, HamonTheme theme) {
		if (!scrolls()) {
			return;
		}
		HamonWindow.scrollBar(graphics, theme, barX, barY, track, thumbY(), thumb());
	}

	/** A thin bar in the colours of a dark window (the Hamon pages): a faint track and a light thumb. */
	public void renderThin(GuiGraphics graphics, int trackColor, int thumbColor) {
		if (!scrolls()) {
			return;
		}
		graphics.fill(barX, barY, barX + barWidth, barY + track, trackColor);
		int thumbY = thumbY();
		graphics.fill(barX, thumbY, barX + barWidth, thumbY + thumb(), thumbColor);
	}
}
