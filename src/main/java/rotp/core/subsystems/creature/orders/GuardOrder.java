package rotp.core.subsystems.creature.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.TargetDirective;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * 護衛: stays near its ward (its issuer, or a friend given) and goes for whoever hurts the ward or has it as its target,
 * within {@link #GUARD_RADIUS} blocks of it.
 */
public final class GuardOrder implements OrderBehaviour {
	static final double GUARD_RADIUS = 12.0D;
	static final double NEAR = 2.0D;
	static final double FAR = 5.0D;
	private static final int SCAN_INTERVAL = 5;

	@Override
	public void start(OrderContext order, boolean resumed) {
		LivingEntity ward = ward(order);
		if (ward != null) {
			order.request(MoveDirective.follow(ward, 1.1D, NEAR, FAR).withEngageRadius(GUARD_RADIUS));
		}
	}

	@Override
	@Nullable
	public OrderEndReason tick(OrderContext order) {
		Mob creature = order.creature();
		LivingEntity ward = ward(order);
		if (ward == null) {
			if (order.param().shape() == OrderParam.Shape.ENTITY) {
				return OrderEndReason.TARGET_LOST;
			}
			ControlHandle held = order.handle(ControlSlot.MOVE);
			if (held == null || ((MoveDirective) held.directive()).kind() != MoveDirective.Kind.TO) {
				order.request(MoveDirective.to(creature.position(), 1.0D, OrderPlaces.HOLD_RADIUS));
			}
			order.release(ControlSlot.TARGET);
			return null;
		}
		ControlHandle move = order.handle(ControlSlot.MOVE);
		if (move == null || ((MoveDirective) move.directive()).entity() != ward) {
			order.request(MoveDirective.follow(ward, 1.1D, NEAR, FAR).withEngageRadius(GUARD_RADIUS));
		}
		ControlHandle fight = order.handle(ControlSlot.TARGET);
		LivingEntity current = fight != null ? ((TargetDirective) fight.directive()).target() : null;
		if (current != null && (current.distanceToSqr(ward) > GUARD_RADIUS * GUARD_RADIUS * 2.0D
				|| CreatureBonds.relation(creature, current).isFriendly())) {
			order.release(ControlSlot.TARGET);
			current = null;
		}
		if (current == null && creature.tickCount % SCAN_INTERVAL == 0) {
			LivingEntity threat = threat(order, creature, ward);
			if (threat != null) {
				order.request(TargetDirective.of(threat));
			}
		}
		return null;
	}

	@Override
	@Nullable
	public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
		if (param.shape() == OrderParam.Shape.ENTITY && creature.level() instanceof ServerLevel level) {
			Entity entity = param.resolveEntity(level);
			if (!(entity instanceof LivingEntity living) || living == creature) {
				return CreatureOrders.REFUSED_BAD_PARAM;
			}
			Relation relation = CreatureBonds.relation(creature, living);
			if (!relation.isFriendly()) {
				return CreatureOrders.REFUSED_BAD_PARAM;
			}
		}
		return null;
	}

	@Nullable
	private static LivingEntity ward(OrderContext order) {
		Entity ward = order.param().shape() == OrderParam.Shape.ENTITY ? order.paramEntity() : order.issuerPlayer();
		return ward instanceof LivingEntity living && living.isAlive() && living.level() == order.creature().level()
				? living : null;
	}

	@Nullable
	private static LivingEntity threat(OrderContext order, Mob creature, LivingEntity ward) {
		return OwnerThreats.nearest(creature, ward, order.issuer(), GUARD_RADIUS);
	}
}
