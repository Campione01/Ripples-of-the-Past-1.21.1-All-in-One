package rotp.core.subsystems.creature.orders;

import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.creature.OrderParam;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** 召回: a Go to its issuer, with the profile's Go to numbers (a minute when the profile offers no Go to). */
public final class RecallOrder implements OrderBehaviour {
	static final int DEFAULT_TICKS = 60 * 20;

	@Override
	public void start(OrderContext order, boolean resumed) {
		Mob creature = order.creature();
		ServerPlayer issuer = order.issuerPlayer();
		if (issuer == null || issuer.level() != creature.level()) {
			return;
		}
		CommanderProfile profile = CreatureOrders.profile(order.profile());
		OrderLimits limits = profile != null ? profile.limits(CoreOrders.GO_TO.getId(), issuer) : null;
		// a profile's Go to of no time limit gives one: it ends on arrival anyway
		int ticks = limits != null ? limits.maxTicks() : DEFAULT_TICKS;
		CreatureOrders.impose(creature, CoreOrders.GO_TO.get(),
				OrderParam.position(issuer.level().dimension(), issuer.position()), order.issuer(), order.profile(), ticks,
				false, order.isImplicit());
	}
}
