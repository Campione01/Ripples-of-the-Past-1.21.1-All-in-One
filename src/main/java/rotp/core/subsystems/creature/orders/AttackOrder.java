package rotp.core.subsystems.creature.orders;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.TargetDirective;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * 攻擊: holds one target, which the creature's own fighting goals then go for. Ends with the target: dead, gone, in
 * another dimension, out of reach ({@link #LOSE_DISTANCE} blocks for {@link #LOSE_AFTER_TICKS} ticks), or become the
 * owner's or a friend. The target is the owner's fight meanwhile, so his other creatures in the Defensive stance join.
 */
public final class AttackOrder implements OrderBehaviour {
	static final double LOSE_DISTANCE = 48.0D;
	static final int LOSE_AFTER_TICKS = 100;
	private static final String FAR_TICKS = "FarTicks";

	@Override
	public void start(OrderContext order, boolean resumed) {
		LivingEntity target = target(order);
		if (target != null) {
			order.request(TargetDirective.of(target));
			OwnerCombatMemory.markFight(order.issuer(), target.getUUID(), order.creature().level().getGameTime());
		}
	}

	@Override
	public OrderEndReason tick(OrderContext order) {
		Mob creature = order.creature();
		LivingEntity target = target(order);
		if (target == null) {
			return OrderEndReason.TARGET_LOST;
		}
		if (CreatureBonds.relation(creature, target).isFriendly()) {
			return OrderEndReason.TARGET_FRIENDLY;
		}
		if (creature.distanceToSqr(target) > LOSE_DISTANCE * LOSE_DISTANCE) {
			int far = order.data().getInt(FAR_TICKS) + 1;
			order.data().putInt(FAR_TICKS, far);
			if (far >= LOSE_AFTER_TICKS) {
				return OrderEndReason.TARGET_LOST;
			}
		}
		else if (order.data().contains(FAR_TICKS)) {
			order.data().remove(FAR_TICKS);
		}
		ControlHandle held = order.handle(ControlSlot.TARGET);
		if (held == null || ((TargetDirective) held.directive()).target() != target) {
			order.request(TargetDirective.of(target));
		}
		if (creature.tickCount % 20 == 0) {
			OwnerCombatMemory.markFight(order.issuer(), target.getUUID(), creature.level().getGameTime());
		}
		return null;
	}

	private static LivingEntity target(OrderContext order) {
		Entity entity = order.paramEntity();
		return entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved() ? living : null;
	}
}
