package rotp.core.api.creature;

/**
 * A profile's numbers for one order: its longest time, the wait before the same issuer may give it again, and the
 * Stand stamina it costs per creature ordered. A longest time of {@link #UNLIMITED} (0) is no time limit: the order
 * lasts until it is replaced or cancelled, its issuer may no longer give it, its target is gone, or a nullification
 * ends it (the owner: 「恐龍指令一般無時間限制」).
 */
public record OrderLimits(int maxTicks, int cooldownTicks, float stamina) {
	/** No time limit. */
	public static final int UNLIMITED = 0;

	public OrderLimits {
		if (maxTicks < 0 || cooldownTicks < 0 || stamina < 0.0F) {
			throw new IllegalArgumentException("Negative order limits: " + maxTicks + ", " + cooldownTicks + ", " + stamina);
		}
	}

	public static OrderLimits of(int maxTicks, int cooldownTicks, float stamina) {
		return new OrderLimits(maxTicks, cooldownTicks, stamina);
	}

	/** In seconds; a longest time of 0 seconds is no time limit. */
	public static OrderLimits seconds(double maxSeconds, double cooldownSeconds, float stamina) {
		return new OrderLimits((int) Math.round(maxSeconds * 20.0D), (int) Math.round(cooldownSeconds * 20.0D), stamina);
	}

	public static OrderLimits unlimited(double cooldownSeconds, float stamina) {
		return seconds(0.0D, cooldownSeconds, stamina);
	}

	public boolean isUnlimited() {
		return maxTicks == UNLIMITED;
	}
}
