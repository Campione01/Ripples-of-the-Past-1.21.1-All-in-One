package rotp.core.client.ui.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import rotp.core.config.client.screen.PaperKit;

/**
 * A screen's hover box: what a player needs to know of an item beyond its small text (limits, costs, times, what it does
 * to others), shown once the pointer has rested {@link HoverTipRules#DELAY_MILLIS} on that small text. A page's colour
 * at about 78% opacity with a one-pixel edge, at most {@link HoverTipRules#MAX_WIDTH} wide, beside the pointer, over
 * everything else on the screen. No sound.
 * <p>
 * Use: while drawing, each item under the pointer calls {@link #offer}; the screen calls {@link #render} last, and
 * {@link #cancel} on a click, a scroll or a drag.
 */
public final class HoverTip {
	private static final float ON_TOP = 400F;
	private final HoverTipRules.Timer timer = new HoverTipRules.Timer();
	private final int page;
	private final int edge;
	private final int ink;
	@Nullable private Object offered;
	@Nullable private Supplier<List<Component>> lines;
	private boolean shown;

	/** {@code page}: the box's colour (drawn see-through); {@code edge}: its border; {@code ink}: the words. */
	public HoverTip(int page, int edge, int ink) {
		this.page = page;
		this.edge = edge;
		this.ink = ink;
	}

	/** On the paper of the settings screen and the JoJo menu's pages. */
	public static HoverTip onPaper() {
		return new HoverTip(PaperKit.PAPER, PaperKit.LINE, PaperKit.INK);
	}

	/** In vanilla's tooltip colours, for the Hamon windows (as Choose Lifeform's). */
	public static HoverTip vanilla() {
		return new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
	}

	/**
	 * A setting's small text with its hover text under it, for a screen that shows the setting as a button with one plain
	 * tooltip instead of a row: {@code labelKey + ".tooltip"} and, when it is not empty, {@code labelKey + ".hover"}.
	 */
	public static Component smallTextAndHover(String labelKey) {
		MutableComponent text = Component.translatable(labelKey + ".tooltip");
		String hover = Language.getInstance().getOrDefault(labelKey + ".hover", "");
		return hover.isBlank() ? text : text.append("\n").append(hover);
	}

	/**
	 * While drawing: the item whose small text covers this box offers what its hover box says, when the pointer is on it.
	 * {@code item} names the item across frames (its key, or the widget itself); the lines are asked for only when shown.
	 */
	public void offer(Object item, int x, int y, int width, int height, int mouseX, int mouseY, Supplier<List<Component>> lines) {
		if (mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height) {
			this.offered = item;
			this.lines = lines;
		}
	}

	/** The same for an item that is a widget (a button with no small text): the widget is its own item. */
	public void offer(AbstractWidget widget, int mouseX, int mouseY, Supplier<List<Component>> lines) {
		if (widget.visible) {
			offer(widget, widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(), mouseX, mouseY, lines);
		}
	}

	/** A click, a scroll or a drag: the box goes, and stays away until the pointer leaves the item. */
	public void cancel() {
		timer.cancel();
	}

	/** Whether the box was drawn on the last frame. */
	public boolean shown() {
		return shown;
	}

	/** Last in the screen's render, after its lists and tooltips. Takes this frame's offer. */
	public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		Object item = offered;
		Supplier<List<Component>> source = lines;
		offered = null;
		lines = null;
		shown = false;
		if (!timer.step(item, Util.getMillis()) || source == null) {
			return;
		}
		List<FormattedCharSequence> wrapped = new ArrayList<>();
		for (Component line : source.get()) {
			wrapped.addAll(CjkText.split(font, line, HoverTipRules.TEXT_WIDTH));
		}
		if (wrapped.isEmpty()) {
			return;
		}
		int widest = 0;
		for (FormattedCharSequence line : wrapped) {
			widest = Math.max(widest, font.width(line));
		}
		int width = HoverTipRules.boxWidth(widest);
		int height = HoverTipRules.boxHeight(wrapped.size());
		int x = HoverTipRules.place(mouseX, width, graphics.guiWidth());
		int y = HoverTipRules.place(mouseY, height, graphics.guiHeight());
		graphics.pose().pushPose();
		graphics.pose().translate(0F, 0F, ON_TOP);
		graphics.fill(x, y, x + width, y + height, HoverTipRules.background(page));
		graphics.renderOutline(x, y, width, height, 0xFF000000 | edge);
		int textX = x + HoverTipRules.BORDER + HoverTipRules.PADDING;
		int textY = y + HoverTipRules.BORDER + HoverTipRules.PADDING;
		for (FormattedCharSequence line : wrapped) {
			graphics.drawString(font, line, textX, textY, ink, false);
			textY += HoverTipRules.LINE_HEIGHT;
		}
		graphics.pose().popPose();
		shown = true;
	}
}
