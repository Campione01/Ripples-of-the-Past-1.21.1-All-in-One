package rotp.core.subsystems.entity_puppetcontrol.client;

import net.minecraft.client.Minecraft;

/**
 * The attack indicator at the crosshair while somebody else's body is steered: how long it takes until that body can strike
 * or shoot again, as the server told it. Client.
 */
public final class RestSign {
	/** About what a body needs from one blow to the next; vanilla shows that somebody is in reach only for what strikes slowly. */
	public static final float SLOW_BLOW_TICKS = 20.0F;

	private int restTicks;
	private int restTicksLeft;

	/** It struck or shot and cannot again for so long; a longer rest is not cut short. */
	public void show(int ticks) {
		if (ticks > restTicksLeft) {
			restTicks = ticks;
			restTicksLeft = ticks;
		}
	}

	public void tick() {
		tick(Minecraft.getInstance().isPaused());
	}

	void tick(boolean paused) {
		if (!paused && restTicksLeft > 0) {
			restTicksLeft--;
		}
	}

	/** From 0 to 1. */
	public float readyShare() {
		return restTicksLeft > 0 ? 1.0F - (float) restTicksLeft / restTicks : 1.0F;
	}
}
