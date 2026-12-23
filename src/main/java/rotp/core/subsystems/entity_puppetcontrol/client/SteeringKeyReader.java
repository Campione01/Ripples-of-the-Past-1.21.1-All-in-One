package rotp.core.subsystems.entity_puppetcontrol.client;

import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.player.Input;

/** The movement keys as they are meant for a steered body, once a tick. Client. */
public final class SteeringKeyReader {
	/** Two taps of the forward key within this time make it run, as they do for one's own body. */
	private static final int DOUBLE_TAP_TICKS = 7;

	private SteeringKeys keys = SteeringKeys.NONE;
	private boolean forwardWasDown;
	private int ticksSinceForwardTap = DOUBLE_TAP_TICKS;

	// the impulses would be those of the user's own body, slow while it crawls or sneaks
	public SteeringKeys read(Input input, Options options) {
		float forward = (input.up ? 1.0F : 0.0F) - (input.down ? 1.0F : 0.0F);
		float left = (input.left ? 1.0F : 0.0F) - (input.right ? 1.0F : 0.0F);
		boolean tapped = input.up && !forwardWasDown;
		boolean doubleTap = tapped && ticksSinceForwardTap < DOUBLE_TAP_TICKS;
		ticksSinceForwardTap = tapped ? 0 : Math.min(ticksSinceForwardTap + 1, DOUBLE_TAP_TICKS);
		forwardWasDown = input.up;
		boolean sprint = forward > 0.0F && (keys.sprint() || doubleTap || options.keySprint.isDown());
		keys = new SteeringKeys(forward, left, input.jumping, input.shiftKeyDown, sprint);
		return keys;
	}

	/** As they were read last. */
	public SteeringKeys keys() {
		return keys;
	}

	/** Whether the key went down since it was asked last, even if it is up again; vanilla hears nothing of it any more. */
	public static boolean wasClicked(KeyMapping key) {
		boolean clicked = false;
		while (key.consumeClick()) {
			clicked = true;
		}
		return clicked;
	}
}
