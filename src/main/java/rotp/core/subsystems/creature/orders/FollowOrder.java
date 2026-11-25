package rotp.core.subsystems.creature.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * 跟隨: keeps within 3 to 6 blocks of its issuer, or of the entity given; holds still where it is while he is offline
 * or elsewhere. An entity given that is gone ends it.
 */
public final class FollowOrder implements OrderBehaviour {
	static final double NEAR = 3.0D;
	static final double FAR = 6.0D;
	static final double SPEED = 1.1D;
	private static final int CHECK_INTERVAL = 10;

	@Override
	public void start(OrderContext order, boolean resumed) {
		aim(order);
	}

	@Override
	@Nullable
	public OrderEndReason tick(OrderContext order) {
		if (order.creature().tickCount % CHECK_INTERVAL == 0) {
			if (order.param().shape() == OrderParam.Shape.ENTITY && !isHere(order, order.paramEntity())) {
				return OrderEndReason.TARGET_LOST;
			}
			aim(order);
		}
		return null;
	}

	private static void aim(OrderContext order) {
		Mob creature = order.creature();
		Entity followed = order.param().shape() == OrderParam.Shape.ENTITY ? order.paramEntity() : order.issuerPlayer();
		ControlHandle held = order.handle(ControlSlot.MOVE);
		if (isHere(order, followed)) {
			if (held == null || ((MoveDirective) held.directive()).entity() != followed) {
				order.request(MoveDirective.follow(followed, SPEED, NEAR, FAR));
			}
		}
		else if (held == null || ((MoveDirective) held.directive()).kind() != MoveDirective.Kind.TO) {
			order.request(MoveDirective.to(creature.position(), 1.0D, OrderPlaces.HOLD_RADIUS));
		}
	}

	private static boolean isHere(OrderContext order, @Nullable Entity followed) {
		return followed != null && followed.isAlive() && followed.level() == order.creature().level();
	}
}
