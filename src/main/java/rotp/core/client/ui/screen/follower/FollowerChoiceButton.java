package rotp.core.client.ui.screen.follower;

import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * One of a set of choices (the follow modes, an order's named modes), vanilla's button: the one in force is greyed and
 * cannot be pressed again, as Choose Lifeform's view in force.
 */
final class FollowerChoiceButton extends Button {
	private final boolean chosen;

	FollowerChoiceButton(int width, Component message, boolean chosen, Runnable press) {
		super(0, 0, width, FollowerControls.HEIGHT, message, pressed -> press.run(), DEFAULT_NARRATION);
		this.chosen = chosen;
		this.active = !chosen;
	}

	boolean chosen() {
		return chosen;
	}
}
