package rotp.core.subsystems.creature.orders;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;

/** 全部取消: ends every order of the creature but its birth modifiers. */
public final class ClearOrder implements OrderBehaviour {
	@Override
	public void start(OrderContext order, boolean resumed) {
		CreatureOrders.clear(order.creature());
	}
}
