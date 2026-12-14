package rotp.core.client.ui.screen.follower;

import java.util.function.IntConsumer;

import rotp.core.api.creature.OrderVariants;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/**
 * The time an order with a time is given for, on the panel: 5-second steps up to the order's longest, vanilla's slider;
 * the wheel steps it too.
 */
final class FollowerTimeSlider extends AbstractSliderButton {
	static final int WIDTH = 96;
	private final int maxTicks;
	private final IntConsumer changed;
	private int ticks;

	FollowerTimeSlider(int ticks, int maxTicks, IntConsumer changed) {
		super(0, 0, WIDTH, FollowerControls.HEIGHT, Component.empty(), OrderVariants.shareOf(ticks, maxTicks));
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
}
