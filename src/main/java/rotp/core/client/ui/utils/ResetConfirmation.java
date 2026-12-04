package rotp.core.client.ui.utils;

import java.util.function.Consumer;

/**
 * A reset that waits for a yes. The button only asks: nothing is reset until the answer comes back accepted, and an answer
 * counts once, so a dialog that reports twice (its button, then its close) cannot reset on the second.
 */
public final class ResetConfirmation {
	/** Shows the question; {@code answer} is called with whether the player accepted. */
	@FunctionalInterface
	public interface Dialog {
		void show(Consumer<Boolean> answer);
	}

	private ResetConfirmation() {}

	public static void ask(Dialog dialog, Runnable reset) {
		boolean[] answered = new boolean[1];
		dialog.show(accepted -> {
			if (answered[0]) {
				return;
			}
			answered[0] = true;
			if (accepted) {
				reset.run();
			}
		});
	}
}
