package rotp.core.api.creature;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * What an order makes its creature do, on the server. One object serves every order of its type: whatever must last is
 * kept in {@link OrderContext#data()} (saved) or asked of MobControl through the context (released by the core).
 */
public interface OrderBehaviour {
	/**
	 * The order begins; also when it is given back after a reload, after a Go to it was pushed under, or after a
	 * suspension ({@code resumed} true): then it asks for its slots again from its data. An INSTANT order does all its
	 * work here.
	 */
	void start(OrderContext order, boolean resumed);

	/** Each of the creature's ticks while the order lives (frozen time and unloaded chunks pass none); a reason ends it. */
	@Nullable
	default OrderEndReason tick(OrderContext order) {
		return null;
	}

	/** Whether elapsed level time advances this order while its creature is unloaded. */
	default boolean ticksWhileUnloaded() {
		return false;
	}

	/** Called from the creature's tick when the timer runs out. Return null to wait another tick. */
	@Nullable
	default OrderEndReason expire(OrderContext order) {
		return OrderEndReason.EXPIRED;
	}

	/** The order ends; the core releases its slots after this. */
	default void stop(OrderContext order, OrderEndReason reason) {}

	/**
	 * The order is set aside for a while (a Go to pushed it under); the core releases its slots after this, and calls
	 * {@link #start} with {@code resumed} true when it is given back. Its time keeps running meanwhile.
	 */
	default void suspend(OrderContext order) {}

	/**
	 * A check of the parameter for this creature when the order is given, beyond its kind: a translation key refuses
	 * the order.
	 */
	@Nullable
	default String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
		return null;
	}
}
