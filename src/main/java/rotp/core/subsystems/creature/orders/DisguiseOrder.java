package rotp.core.subsystems.creature.orders;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 偽裝埋伏 (the owner's words: 「偽裝不固定方塊種類，目前建議只能針對中小體型生物/恐龍（比中型小）使用，直接藏到指定的方塊/非生物實體內，
 * 檢測到敵方生物/玩家接近到一格範圍內時自動觸發，或者由玩家主動解除偽裝使其現身並按規則行動」): a creature smaller than medium goes to a
 * block of any kind or a non-living entity and hides inside it: unseen, unhurt, untargeted, its AI held, no gravity and
 * no collision, moving with the entity it hides in. It comes out when a player who is no friend, or a monster or a
 * HOSTILE mob, comes within {@link CreatureDisguise#TRIGGER_RANGE} block of the hiding place, when its owner reveals it
 * (cancels the order), when the order's time runs out, or when the hiding place is gone; then it acts by its rules:
 * friend and foe, its species' instincts, and the orders it still holds.
 */
public final class DisguiseOrder implements OrderBehaviour {
	static final int TRAVEL_TICKS = 30 * 20;
	static final double HIDE_FROM = 2.5D;
	private static final int TRIGGER_CHECK_INTERVAL = 2;
	private static final String PHASE = "Phase";
	private static final String TRAVELLED = "Travelled";
	private static final String BLOCK = "Block";
	private static final String BLOCK_ID = "BlockId";
	private static final String HIDDEN = "Hidden";
	private static final int TRAVEL = 0;
	private static final int HIDING = 1;

	@Override
	public void start(OrderContext order, boolean resumed) {
		Mob creature = order.creature();
		CompoundTag data = order.data();
		if (!resumed && order.param().shape() == OrderParam.Shape.POSITION) {
			BlockPos pos = order.param().blockPos();
			data.put(BLOCK, NbtUtils.writeBlockPos(pos));
			data.putString(BLOCK_ID, BuiltInRegistries.BLOCK.getKey(creature.level().getBlockState(pos).getBlock()).toString());
		}
		if (data.getInt(PHASE) == HIDING) {
			hide(order, creature);
			return;
		}
		Vec3 place = placeCentre(order);
		if (place != null && creature.position().distanceToSqr(place) <= HIDE_FROM * HIDE_FROM) {
			hide(order, creature);
		}
		else {
			travel(order);
		}
	}

	@Override
	@Nullable
	public OrderEndReason tick(OrderContext order) {
		Mob creature = order.creature();
		CompoundTag data = order.data();
		if (placeLost(order)) {
			return OrderEndReason.PLACE_LOST;
		}
		if (data.getInt(PHASE) == TRAVEL) {
			Vec3 place = placeCentre(order);
			if (place != null && creature.position().distanceToSqr(place) <= HIDE_FROM * HIDE_FROM) {
				hide(order, creature);
				return null;
			}
			int travelled = data.getInt(TRAVELLED) + 1;
			data.putInt(TRAVELLED, travelled);
			ControlHandle move = order.handle(ControlSlot.MOVE);
			if (travelled >= TRAVEL_TICKS || move != null && move.failedPaths() >= OrderPlaces.UNREACHABLE_AFTER) {
				return OrderEndReason.UNREACHABLE;
			}
			if (order.paramEntity() != null && creature.tickCount % 10 == 0) {
				travel(order);
			}
			return null;
		}
		if (!CreatureDisguise.isHeld(creature)) {
			// let out by someone else's hand (an add-on's release)
			return OrderEndReason.CANCELLED;
		}
		if (creature.tickCount % TRIGGER_CHECK_INTERVAL == 0 && CreatureDisguise.foeNear(creature)) {
			return OrderEndReason.TRIGGERED;
		}
		return null;
	}

	@Override
	public void stop(OrderContext order, OrderEndReason reason) {
		emerge(order, order.creature());
	}

	@Override
	public void suspend(OrderContext order) {
		emerge(order, order.creature());
		order.data().putInt(PHASE, TRAVEL);
		order.data().remove(TRAVELLED);
	}

	@Override
	@Nullable
	public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
		if (!(creature.level() instanceof ServerLevel level)) {
			return CreatureOrders.REFUSED_HIDING_PLACE;
		}
		if (param.shape() == OrderParam.Shape.POSITION) {
			return CreatureDisguise.canHideAt(level, param.blockPos()) ? null : CreatureOrders.REFUSED_HIDING_PLACE;
		}
		Entity entity = param.resolveEntity(level);
		return entity != null && CreatureDisguise.canHideIn(entity) ? null : CreatureOrders.REFUSED_HIDING_PLACE;
	}

	/** Where the creature of this disguise order hides (or goes to hide). */
	@Nullable
	public static CreatureDisguise.HidingPlace hidingPlace(OrderContext order) {
		if (order.param().shape() == OrderParam.Shape.ENTITY) {
			UUID id = order.param().entityId();
			Entity entity = order.paramEntity();
			return new CreatureDisguise.HidingPlace(null, id, entity != null ? entity.getId() : -1);
		}
		BlockPos pos = blockOf(order);
		return pos != null ? new CreatureDisguise.HidingPlace(pos, null, -1) : null;
	}

	private static void travel(OrderContext order) {
		Entity entity = order.paramEntity();
		if (entity != null) {
			order.request(MoveDirective.follow(entity, 1.0D, 1.0D, 1.5D));
			return;
		}
		BlockPos pos = blockOf(order);
		if (pos != null) {
			order.request(MoveDirective.to(Vec3.atBottomCenterOf(pos.above()), 1.0D, 1.0D));
		}
	}

	private static void hide(OrderContext order, Mob creature) {
		CompoundTag data = order.data();
		data.putInt(PHASE, HIDING);
		data.remove(TRAVELLED);
		order.release(ControlSlot.MOVE);
		order.release(ControlSlot.LOOK);
		order.release(ControlSlot.TARGET);
		Entity entity = order.paramEntity();
		BlockPos pos = order.param().shape() == OrderParam.Shape.POSITION ? blockOf(order) : null;
		boolean held = entity != null ? CreatureDisguise.hold(creature, entity) : pos != null && CreatureDisguise.hold(creature, pos);
		data.putBoolean(HIDDEN, held);
	}

	private static void emerge(OrderContext order, Mob creature) {
		CompoundTag data = order.data();
		if (data.getBoolean(HIDDEN)) {
			data.putBoolean(HIDDEN, false);
			CreatureDisguise.release(creature);
		}
	}
	private static boolean placeLost(OrderContext order) {
		if (order.param().shape() == OrderParam.Shape.ENTITY) {
			Entity entity = order.paramEntity();
			return entity == null || !entity.isAlive();
		}
		BlockPos pos = blockOf(order);
		if (pos == null) {
			return true;
		}
		Mob creature = order.creature();
		if (!creature.level().isLoaded(pos)) {
			return false;
		}
		BlockState state = creature.level().getBlockState(pos);
		ResourceLocation saved = ResourceLocation.tryParse(order.data().getString(BLOCK_ID));
		return state.isAir() || saved != null && !saved.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
	}

	@Nullable
	private static BlockPos blockOf(OrderContext order) {
		return NbtUtils.readBlockPos(order.data(), BLOCK).orElseGet(() -> order.param().shape() == OrderParam.Shape.POSITION
				? order.param().blockPos() : null);
	}

	@Nullable
	private static Vec3 placeCentre(OrderContext order) {
		AABB box = placeBox(order);
		return box != null ? box.getCenter() : null;
	}

	@Nullable
	private static AABB placeBox(OrderContext order) {
		Entity entity = order.paramEntity();
		if (entity != null) {
			return entity.getBoundingBox();
		}
		BlockPos pos = order.param().shape() == OrderParam.Shape.POSITION ? blockOf(order) : null;
		return pos != null ? new AABB(pos) : null;
	}
}
