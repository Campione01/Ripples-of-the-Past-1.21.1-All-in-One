package rotp.core.subsystems.creature.orders;

import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderParam;

import net.minecraft.world.phys.Vec3;

/**
 * 待命: holds within 1.5 blocks of a point (where it stands, or the point given): no stroll, panic or tempt moves it;
 * it fights only what comes within {@link #ENGAGE_RADIUS} blocks of the point, and comes back after.
 */
public final class StayOrder implements OrderBehaviour {
	static final double ENGAGE_RADIUS = 4.0D;
	private static final String POINT = "Point";

	@Override
	public void start(OrderContext order, boolean resumed) {
		Vec3 point = OrderPlaces.getPoint(order.data(), POINT);
		if (point == null) {
			OrderParam param = order.param();
			point = param.shape() == OrderParam.Shape.POSITION ? param.position() : order.creature().position();
			OrderPlaces.putPoint(order.data(), POINT, point);
		}
		order.request(MoveDirective.to(point, 1.0D, OrderPlaces.HOLD_RADIUS).withEngageRadius(ENGAGE_RADIUS));
	}
}
