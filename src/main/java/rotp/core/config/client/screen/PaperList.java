package rotp.core.config.client.screen;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.util.Mth;
import rotp.core.client.ui.utils.ScrollPaging;

/**
 * A list on paper: no dark backdrop, the paper strip of the Stand skills page as its scroll bar, the paper's own shade at an
 * edge with more beyond it, and a wheel that glides. A click on the bar above or below the thumb turns a page (the list's
 * height), the thumb follows the mouse, Page Up and Page Down turn a page and Home and End go to either end; a screen whose
 * search field has the keys hands them on with {@link #pageKey}, {@link #pageBy} or {@link #scrollToEnd}.
 */
abstract class PaperList<E extends ContainerObjectSelectionList.Entry<E>> extends ContainerObjectSelectionList<E> {
	private static final int MIN_THUMB = 18;
	private static final double GLIDE_PER_SECOND = 18;

	private double glideTarget;
	private boolean gliding;
	private boolean gliderMoving;
	private long lastFrame;
	private boolean thumbHeld;
	private double thumbStartY;
	private double thumbStartAmount;

	PaperList(Minecraft minecraft, int x, int y, int width, int height, int rowHeight) {
		super(minecraft, width, height, y, rowHeight);
		setX(x);
		centerListVertically = false;
	}

	@Override
	public int getRowWidth() {
		return width - 12;
	}

	@Override
	public int getRowLeft() {
		return getX() + 6;
	}

	@Override
	protected int getScrollbarPosition() {
		return getRight() - 6;
	}

	// the base class draws vanilla's bar when this says so; ours is in renderDecorations
	@Override
	protected boolean scrollbarVisible() {
		return false;
	}

	@Override
	protected void renderListBackground(GuiGraphics graphics) {
	}

	@Override
	protected void renderListSeparators(GuiGraphics graphics) {
	}

	private int thumbSize() {
		return Math.min(ScrollPaging.thumb(height, height, getMaxPosition(), MIN_THUMB), height - 4);
	}

	private int thumbTop(int thumb) {
		return ScrollPaging.thumbTop(height, thumb, getScrollAmount(), getMaxScroll());
	}

	private double page() {
		return ScrollPaging.page(height);
	}

	/** Turns {@code pages} pages, the list's height each (negative: up), gliding as the wheel does. */
	public void pageBy(int pages) {
		glideTo(settledAmount() + pages * page());
	}

	/** Goes to the end of the list, or to its top. */
	public void scrollToEnd(boolean end) {
		glideTo(end ? getMaxScroll() : 0);
	}

	private boolean onBar(double mouseX, double mouseY) {
		return mouseX >= getScrollbarPosition() && mouseX < getScrollbarPosition() + 6 && mouseY >= getY() && mouseY < getBottom();
	}

	private void glideTo(double target) {
		glideTarget = Mth.clamp(target, 0, getMaxScroll());
		gliding = true;
		lastFrame = Util.getMillis();
	}

	private double settledAmount() {
		return gliding ? glideTarget : getScrollAmount();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		glideTo(settledAmount() - scrollY * itemHeight * 1.5);
		return true;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0 && getMaxScroll() > 0 && onBar(mouseX, mouseY)) {
			int thumb = thumbSize();
			double target = ScrollPaging.trackClick(mouseY - getY(), thumbTop(thumb), thumb, settledAmount(), getMaxScroll(), page());
			if (Double.isNaN(target)) {
				gliding = false;
				thumbHeld = true;
				thumbStartY = mouseY;
				thumbStartAmount = getScrollAmount();
			}
			else {
				glideTo(target);
			}
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (thumbHeld && button == 0) {
			setScrollAmount(ScrollPaging.drag(thumbStartAmount, mouseY - thumbStartY, height, thumbSize(), getMaxScroll()));
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (thumbHeld && button == 0) {
			thumbHeld = false;
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	/** Whether a text field in a row has the keys: Home and End are then its own. */
	private boolean typingInRow() {
		E row = getFocused();
		return row != null && row.getFocused() instanceof EditBox;
	}

	/**
	 * Page Up, Page Down, Home and End for this list, also while the screen's focus is elsewhere ({@code screenFocus}); Home
	 * and End are left to a text field that has the focus.
	 */
	public boolean pageKey(int key, @Nullable GuiEventListener screenFocus) {
		if (!ScrollPaging.isPagingKey(key) || getMaxScroll() <= 0) {
			return false;
		}
		boolean homeAndEnd = !(screenFocus instanceof EditBox) && !typingInRow();
		double target = ScrollPaging.keyTarget(key, settledAmount(), getMaxScroll(), page(), homeAndEnd);
		if (Double.isNaN(target)) {
			return false;
		}
		glideTo(target);
		return true;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		return pageKey(keyCode, null) || super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void setScrollAmount(double scroll) {
		super.setScrollAmount(scroll);
		if (!gliderMoving) {
			gliding = false;
		}
	}

	@Override
	public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (gliding) {
			long now = Util.getMillis();
			double blend = 1 - Math.exp(-GLIDE_PER_SECOND * (now - lastFrame) / 1000D);
			lastFrame = now;
			double next = getScrollAmount() + (glideTarget - getScrollAmount()) * blend;
			if (Math.abs(glideTarget - next) < 0.5) {
				next = glideTarget;
				gliding = false;
			}
			gliderMoving = true;
			setScrollAmount(next);
			gliderMoving = false;
		}
		super.renderWidget(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	protected void renderDecorations(GuiGraphics graphics, int mouseX, int mouseY) {
		int maxScroll = getMaxScroll();
		PaperUi.scrollShadows(graphics, getX(), getY(), getRight(), getBottom(),
				getScrollAmount() > 0.5, maxScroll > 0 && getScrollAmount() < maxScroll - 0.5);
		if (maxScroll <= 0) {
			return;
		}
		int thumb = thumbSize();
		PaperUi.scrollBar(graphics, getScrollbarPosition(), getY(), height, getY() + thumbTop(thumb), thumb,
				thumbHeld || onBar(mouseX, mouseY));
	}
}
