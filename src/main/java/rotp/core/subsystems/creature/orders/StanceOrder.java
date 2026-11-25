package rotp.core.subsystems.creature.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Stance;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * 姿態: Passive, Defensive or Aggressive for the order's time, then Natural again. A target the new stance refuses is
 * dropped at once, and checked again every second.
 */
public final class StanceOrder implements OrderBehaviour {
	private static final int CHECK_INTERVAL = 20;

	@Override
	public void start(OrderContext order, boolean resumed) {
		dropRefusedTarget(order.creature());
	}

	@Override
	@Nullable
	public OrderEndReason tick(OrderContext order) {
		if (order.creature().tickCount % CHECK_INTERVAL == 0) {
			dropRefusedTarget(order.creature());
		}
		return null;
	}

	@Override
	@Nullable
	public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
		Stance stance = Stance.byId(param.mode());
		return stance == null || stance == Stance.NATURAL ? CreatureOrders.REFUSED_BAD_PARAM : null;
	}

	private static void dropRefusedTarget(Mob creature) {
		LivingEntity target = creature.getTarget();
		if (target != null && CreatureBonds.refusesTarget(creature, target)) {
			creature.setTarget(null);
		}
	}
}
