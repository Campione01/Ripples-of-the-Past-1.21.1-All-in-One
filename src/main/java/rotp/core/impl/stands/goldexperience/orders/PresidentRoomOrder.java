package rotp.core.impl.stands.goldexperience.orders;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.SummonedStand;

public final class PresidentRoomOrder implements OrderBehaviour {
	private static final String CAPTURED = "Captured";
	private static final int COST = 20;

	@Override public void start(OrderContext context, boolean resumed) {}

	@Override
	@Nullable
	public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
		return (creature.level() instanceof ServerLevel level) ? refusal(creature, param.resolveEntity(level)) : "president_room_target";
	}

	@Nullable
	private static String refusal(Mob creature, @Nullable Entity target) {
		if (!(target instanceof LivingEntity living) || !living.isAlive() || living == creature || living instanceof SummonedStand
				|| living.getBbWidth() >= 4 || living.getBbHeight() >= 4 || BossLikeEntities.is(living)) return "president_room_target";
		return CreatureBonds.relation(creature, living).isFriendly() || CreatureBonds.isFriendlyFire(creature, living)
				? "president_room_friendly" : null;
	}

	@Override
	@Nullable
	public OrderEndReason tick(OrderContext order) {
		Mob creature = order.creature();
		if (!(creature.level() instanceof ServerLevel level)) return OrderEndReason.TARGET_LOST;
		StandPower power = StandPower.get(creature);
		if (power == null || !power.hasPower() || power.getPowerType() != ModStands.MR_PRESIDENT.get()) return OrderEndReason.CANCELLED;
		MrPresidentRoomStateOwner rooms = MrPresidentRoomStateOwner.get(level.getServer());
		if (order.data().hasUUID(CAPTURED)) {
			var room = rooms.findRoomByEntity(order.data().getUUID(CAPTURED));
			return room != null && creature.getUUID().equals(room.turtleUuid()) ? null : OrderEndReason.TARGET_LOST;
		}
		Entity target = order.paramEntity();
		String refusal = refusal(creature, target);
		if (refusal != null) return refusal.equals("president_room_friendly") ? OrderEndReason.TARGET_FRIENDLY : OrderEndReason.TARGET_LOST;
		double reach = creature.hasLineOfSight(target) ? 4 : 2;
		if (creature.distanceToSqr(target) > reach * reach) {
			if (order.handle(ControlSlot.MOVE) == null || creature.tickCount % 10 == 0) {
				order.request(MoveDirective.to(target.position(), 1.0, reach));
			}
			return null;
		}
		if (!StandAbilityStamina.canPay(power, COST)) return OrderEndReason.CANCELLED;
		if (creature instanceof CocoJumboTurtleEntity turtle) rooms.rememberTurtlePosition(turtle);
		else rooms.rememberOwnerPosition(creature);
		rooms.enterTargets(level, creature.getUUID(), List.of(target));
		var entered = rooms.findRoomByEntity(target.getUUID());
		if (entered == null || !creature.getUUID().equals(entered.turtleUuid())) {
			return OrderEndReason.TARGET_LOST;
		}
		StandAbilityStamina.consume((rotp.core.powersystem.ability.Ability) null, power, COST, false);
		order.data().putUUID(CAPTURED, target.getUUID());
		rooms.addKidnapped(creature.getUUID(), target.getUUID(), Math.max(1, order.ticksLeft()));
		order.release(ControlSlot.MOVE);
		return null;
	}

	@Override
	public void stop(OrderContext order, OrderEndReason reason) {
		if (order.data().hasUUID(CAPTURED) && order.creature().level() instanceof ServerLevel level) {
			UUID target = order.data().getUUID(CAPTURED);
			MrPresidentRoomStateOwner.get(level.getServer()).endKidnapping(level.getServer(), order.creature().getUUID(), target);
		}
	}
}
