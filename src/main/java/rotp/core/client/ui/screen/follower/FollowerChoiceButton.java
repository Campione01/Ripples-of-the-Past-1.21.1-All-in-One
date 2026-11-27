package rotp.core.client.ui.screen.follower;

import rotp.core.config.client.screen.PaperKit;

import net.minecraft.network.chat.Component;

/**
 * One of a set of choices (the follow modes, an order's named modes): the one in force is the paper's own pressed
 * button and cannot be pressed again; the others are the panel's paper buttons. A button that may not be pressed for
 * another reason keeps the bare outline.
 */
final class FollowerChoiceButton extends PaperKit.Action {
	private final boolean chosen;

	FollowerChoiceButton(int width, Component message, boolean chosen, Runnable press) {
		super(0, 0, width, PaperKit.CONTROL_HEIGHT, message, press);
		this.chosen = chosen;
		this.active = !chosen;
		setPressed(chosen);
	}

	boolean chosen() {
		return chosen;
	}
}
