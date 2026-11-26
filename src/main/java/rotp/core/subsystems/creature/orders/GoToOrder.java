package rotp.core.subsystems.creature.orders;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;

import net.minecraft.world.phys.Vec3;

/** 前往: walks, flies or swims to the point, then gives the movement order it put aside back. */
public final class GoToOrder implements OrderBehaviour {
	@Override
	public void start(OrderContext order, boolean resumed) {
		Vec3 point = order.param().position();
		if (point != null && sameLevel(order)) {
			order.request(MoveDirective.to(point, 1.0D, 1.0D));
		}
	}

	@Override
	public OrderEndReason tick(OrderContext order) {
		Vec3 point = order.param().position();
		if (point == null) {
			return OrderEndReason.CANCELLED;
		}
		if (!sameLevel(order)) {
			return OrderEndReason.UNREACHABLE;
		}
		if (order.creature().distanceToSqr(point) <= OrderPlaces.ARRIVE_RADIUS * OrderPlaces.ARRIVE_RADIUS) {
			return OrderEndReason.COMPLETED;
		}
		ControlHandle move = order.handle(ControlSlot.MOVE);
		return move != null && move.failedPaths() >= OrderPlaces.UNREACHABLE_AFTER ? OrderEndReason.UNREACHABLE : null;
	}

	private static boolean sameLevel(OrderContext order) {
		return order.creature().level().dimension().equals(order.param().dimension());
	}
}
