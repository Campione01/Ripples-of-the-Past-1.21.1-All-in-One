package rotp.core.api.creature;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/** The server's answer to an order: given to some creatures, or refused with a reason (a translation key). */
public record OrderResult(int ordered, @Nullable String refusalKey) {
	public static final String REFUSAL_PREFIX = "jojo_ripples.order.refused.";

	public static OrderResult ordered(int creatures) {
		return new OrderResult(creatures, null);
	}

	public static OrderResult refused(String reason) {
		return new OrderResult(0, reason.contains(".") ? reason : REFUSAL_PREFIX + reason);
	}

	public boolean isOrdered() {
		return refusalKey == null && ordered > 0;
	}

	public Component message() {
		return refusalKey != null ? Component.translatable(refusalKey) : Component.translatable("jojo_ripples.order.ordered", ordered);
	}
}
