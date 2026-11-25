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
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.TargetDirective;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 追獵 (the owner: 讓他們自動尋路追蹤某個玩家去攻擊): goes after a player anywhere in its dimension and attacks him once
 * within {@link #STRIKE_DISTANCE} blocks. Light by the owner's rule: it walks legs of at most {@link #LEG} blocks that
 * end where entities tick, so it never walks into or loads a chunk that is not running; it aims again at most every
 * {@link #AIM_INTERVAL} ticks, or sooner when he moved more than {@link #MOVED} blocks; while the next leg would end
 * where nothing runs it holds where it is, and gives up after {@link #HOLD_LIMIT} ticks of holding (UNREACHABLE). He
 * logging out, dying, leaving its dimension or turning creative or spectator ends it (TARGET_LOST); his becoming a
 * friend ends it too (TARGET_FRIENDLY).
 */
public final class HuntOrder implements OrderBehaviour {
	public static final double STRIKE_DISTANCE = 16.0D;
	public static final double LEG = 24.0D;
	public static final double MOVED = 4.0D;
	public static final int AIM_INTERVAL = 20;
	public static final int HOLD_LIMIT = 600;
	static final String AIMED_AT = "AimedAt";
	static final String HELD = "Held";
	private static final String HOLDING = "Holding";
	private static final String PREY = "Prey";

	@Override
	public void start(OrderContext order, boolean resumed) {
		Player prey = prey(order);
		if (prey != null) {
			aim(order, prey);
		}
	}

	@Override
	@Nullable
	public OrderEndReason tick(OrderContext order) {
		Mob creature = order.creature();
		Player prey = prey(order);
		if (prey == null) {
			return OrderEndReason.TARGET_LOST;
		}
		if (CreatureBonds.relation(creature, prey).isFriendly()) {
			return OrderEndReason.TARGET_FRIENDLY;
		}
		Vec3 aimed = OrderPlaces.getPoint(order.data(), PREY);
		boolean moved = aimed == null || aimed.distanceToSqr(prey.position()) > MOVED * MOVED;
		if (moved || creature.level().getGameTime() - order.data().getLong(AIMED_AT) >= AIM_INTERVAL) {
			aim(order, prey);
		}
		if (order.data().getBoolean(HOLDING)) {
			int held = order.data().getInt(HELD) + 1;
			order.data().putInt(HELD, held);
			return held >= HOLD_LIMIT ? OrderEndReason.UNREACHABLE : null;
		}
		return null;
	}

	@Override
	@Nullable
	public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
		Entity entity = creature.level() instanceof ServerLevel level ? param.resolveEntity(level) : null;
		return entity instanceof Player prey && prey.isAlive() && !prey.isSpectator() && !prey.isCreative() ? null
				: CreatureOrders.REFUSED_BAD_PARAM;
	}

	private static void aim(OrderContext order, Player prey) {
		Mob creature = order.creature();
		long now = creature.level().getGameTime();
		order.data().putLong(AIMED_AT, now);
		OrderPlaces.putPoint(order.data(), PREY, prey.position());
		double distance = creature.distanceTo(prey);
		if (distance <= STRIKE_DISTANCE) {
			letGo(order);
			order.release(ControlSlot.MOVE);
			ControlHandle held = order.handle(ControlSlot.TARGET);
			if (held == null || ((TargetDirective) held.directive()).target() != prey) {
				order.request(TargetDirective.of(prey));
			}
			OwnerCombatMemory.markFight(order.issuer(), prey.getUUID(), now);
			return;
		}
		order.release(ControlSlot.TARGET);
		Vec3 leg = distance <= LEG ? prey.position()
				: creature.position().add(prey.position().subtract(creature.position()).scale(LEG / distance));
		if (!(creature.level() instanceof ServerLevel level) || !level.isPositionEntityTicking(BlockPos.containing(leg))) {
			// he is beyond what runs: it waits where it is, and gives up in the end
			order.data().putBoolean(HOLDING, true);
			ControlHandle held = order.handle(ControlSlot.MOVE);
			if (held == null || ((MoveDirective) held.directive()).kind() != MoveDirective.Kind.TO
					|| ((MoveDirective) held.directive()).near() != OrderPlaces.HOLD_RADIUS) {
				order.request(MoveDirective.to(creature.position(), 1.0D, OrderPlaces.HOLD_RADIUS));
			}
			return;
		}
		letGo(order);
		order.request(MoveDirective.to(leg, 1.2D, 2.0D));
	}

	private static void letGo(OrderContext order) {
		order.data().remove(HOLDING);
		order.data().remove(HELD);
	}

	@Nullable
	private static Player prey(OrderContext order) {
		Entity entity = order.paramEntity();
		return entity instanceof Player player && player.isAlive() && !player.isSpectator() && !player.isCreative()
				&& player.level() == order.creature().level() ? player : null;
	}
}
