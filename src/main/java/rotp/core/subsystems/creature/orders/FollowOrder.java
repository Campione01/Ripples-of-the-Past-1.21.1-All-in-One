package rotp.core.subsystems.creature.orders;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** 跟隨: keeps within 3 to 6 blocks of its issuer; holds still where it is while he is offline or elsewhere. */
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
	public OrderEndReason tick(OrderContext order) {
		if (order.creature().tickCount % CHECK_INTERVAL == 0) {
			aim(order);
		}
		return null;
	}

	private static void aim(OrderContext order) {
		Mob creature = order.creature();
		ServerPlayer issuer = order.issuerPlayer();
		ControlHandle held = order.handle(ControlSlot.MOVE);
		if (issuer != null && issuer.level() == creature.level() && issuer.isAlive()) {
			if (held == null || ((MoveDirective) held.directive()).entity() != issuer) {
				order.request(MoveDirective.follow(issuer, SPEED, NEAR, FAR));
			}
		}
		else if (held == null || ((MoveDirective) held.directive()).kind() != MoveDirective.Kind.TO) {
			order.request(MoveDirective.to(creature.position(), 1.0D, OrderPlaces.HOLD_RADIUS));
		}
	}
}
