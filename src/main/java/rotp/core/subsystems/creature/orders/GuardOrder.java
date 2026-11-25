package rotp.core.subsystems.creature.orders;

import java.util.List;
import java.util.UUID;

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
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.TargetDirective;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * 護衛: stays near its ward (its issuer, or a friend given) and goes for whoever hurts the ward or has it as its target,
 * within {@link #GUARD_RADIUS} blocks of it.
 */
public final class GuardOrder implements OrderBehaviour {
	static final double GUARD_RADIUS = 12.0D;
	static final double NEAR = 2.0D;
	static final double FAR = 5.0D;
	private static final int SCAN_INTERVAL = 5;
	private static final int HURT_MEMORY_TICKS = 100;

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
		LivingEntity hurtBy = ward.getLastHurtByMob();
		if (hurtBy != null && ward.tickCount - ward.getLastHurtByMobTimestamp() <= HURT_MEMORY_TICKS
				&& isFoe(creature, hurtBy, ward)) {
			return hurtBy;
		}
		AABB area = ward.getBoundingBox().inflate(GUARD_RADIUS);
		List<Mob> near = creature.level().getEntitiesOfClass(Mob.class, area,
				mob -> mob != creature && mob.getTarget() == ward && isFoe(creature, mob, ward));
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob mob : near) {
			double distance = mob.distanceToSqr(ward);
			if (distance < bestDistance) {
				best = mob;
				bestDistance = distance;
			}
		}
		if (best != null) {
			return best;
		}
		if (ward.getUUID().equals(order.issuer()) && creature.level() instanceof ServerLevel level) {
			for (UUID attacker : OwnerCombatMemory.recentAttackers(order.issuer(), level.getGameTime())) {
				if (level.getEntity(attacker) instanceof LivingEntity living && isFoe(creature, living, ward)
						&& living.distanceToSqr(ward) <= GUARD_RADIUS * GUARD_RADIUS) {
					return living;
				}
			}
		}
		return null;
	}

	private static boolean isFoe(Mob creature, LivingEntity other, LivingEntity ward) {
		return other != creature && other != ward && other.isAlive() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(other)
				&& !CreatureBonds.relation(creature, other).isFriendly();
	}
}
