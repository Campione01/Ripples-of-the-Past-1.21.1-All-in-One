package rotp.core.client.ui.screen.follower;

import java.util.function.IntConsumer;

import rotp.core.api.creature.OrderVariants;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/**
 * The time an order with a time is given for, on the panel: 5-second steps up to the order's longest, drawn as the
 * settings screen's paper slider; the wheel steps it too.
 */
final class FollowerTimeSlider extends AbstractSliderButton {
	static final int WIDTH = 96;
	private final int maxTicks;
	private final IntConsumer changed;
	private int ticks;

	FollowerTimeSlider(int ticks, int maxTicks, IntConsumer changed) {
		super(0, 0, WIDTH, PaperKit.CONTROL_HEIGHT, Component.empty(), OrderVariants.shareOf(ticks, maxTicks));
		this.maxTicks = maxTicks;
		this.changed = changed;
		this.ticks = ticks;
		updateMessage();
	}

	int ticks() {
		return ticks;
	}

	@Override
	protected void updateMessage() {
		setMessage(Component.translatable(FollowerControls.TEXT + "time", ticks / 20));
	}

	@Override
	protected void applyValue() {
		set(OrderVariants.ticksAt(value, maxTicks));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!active || scrollY == 0) {
			return false;
		}
		set(Math.max(Math.min(OrderVariants.TICKS_STEP, maxTicks),
				Math.min(maxTicks, ticks + (scrollY > 0 ? OrderVariants.TICKS_STEP : -OrderVariants.TICKS_STEP))));
		value = OrderVariants.shareOf(ticks, maxTicks);
		return true;
	}

	private void set(int ticks) {
		if (ticks != this.ticks) {
			this.ticks = ticks;
			changed.accept(ticks);
		}
		updateMessage();
	}

	@Override
	public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int x = getX();
		int y = getY();
		boolean hot = isHoveredOrFocused() && active;
		graphics.fill(x, y, x + width, y + height, hot ? PaperKit.INK_SOFT : PaperKit.LINE);
		graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, PaperKit.PAPER_LIGHT);
		int handle = x + 1 + (int) (value * (width - 4));
		graphics.fill(x + 1, y + 1, handle, y + height - 1, active ? PaperKit.ACCENT_FILL : PaperKit.PANEL);
		graphics.fill(handle, y + 1, handle + 2, y + height - 1, active ? PaperKit.ACCENT : PaperKit.LINE);
		if (isFocused()) {
			graphics.renderOutline(x - 1, y - 1, width + 2, height + 2, PaperKit.INK);
		}
		var font = Minecraft.getInstance().font;
		Component label = getMessage();
		int textX = x + (width - font.width(label)) / 2;
		int textY = y + (height - 8) / 2;
		// a paper rim keeps the number readable where the handle crosses it, as on the settings screen
		PaperKit.text(graphics, font, label, textX - 1, textY, PaperKit.PAPER_LIGHT);
		PaperKit.text(graphics, font, label, textX + 1, textY, PaperKit.PAPER_LIGHT);
		PaperKit.text(graphics, font, label, textX, textY - 1, PaperKit.PAPER_LIGHT);
		PaperKit.text(graphics, font, label, textX, textY + 1, PaperKit.PAPER_LIGHT);
		PaperKit.text(graphics, font, label, textX, textY, active ? PaperKit.INK : PaperKit.INK_SOFT);
	}
}
