package rotp.core.impl.stands.hierophant;

import net.minecraft.util.Mth;

/**
 * How firmly Hierophant Green still sits in a player's body: 1 as it goes in, less with the time and with every step their
 * player makes against it, 0 when it is out. A client counts on between two messages of the server.
 */
public final class PuppetGrip {
	private int ticksLeft;
	private float struggleShare;

	/** @param struggleShare how far they have fought it off, 0 to 1 */
	public void hear(int ticksLeft, float struggleShare) {
		this.ticksLeft = ticksLeft;
		this.struggleShare = struggleShare;
	}

	public void tick() {
		ticksLeft = Math.max(ticksLeft - 1, 0);
	}

	/** From 1 to 0. */
	public float share(float partialTick) {
		return Mth.clamp((ticksLeft - partialTick) / PlayerReins.STAY_TICKS, 0.0F, 1.0F) * (1.0F - struggleShare);
	}
}
