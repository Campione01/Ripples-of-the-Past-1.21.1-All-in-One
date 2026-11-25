package rotp.core.api.creature;

/**
 * A profile's numbers for one order: its longest time (every order has one), the wait before the same issuer may give
 * it again, and the Stand stamina it costs per creature ordered.
 */
public record OrderLimits(int maxTicks, int cooldownTicks, float stamina) {
	public OrderLimits {
		if (maxTicks < 0 || cooldownTicks < 0 || stamina < 0.0F) {
			throw new IllegalArgumentException("Negative order limits: " + maxTicks + ", " + cooldownTicks + ", " + stamina);
		}
	}

	public static OrderLimits of(int maxTicks, int cooldownTicks, float stamina) {
		return new OrderLimits(maxTicks, cooldownTicks, stamina);
	}

	public static OrderLimits seconds(double maxSeconds, double cooldownSeconds, float stamina) {
		return new OrderLimits((int) Math.round(maxSeconds * 20.0D), (int) Math.round(cooldownSeconds * 20.0D), stamina);
	}
}
