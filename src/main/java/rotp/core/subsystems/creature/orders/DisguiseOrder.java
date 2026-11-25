package rotp.core.subsystems.creature.orders;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Relation;
import rotp.core.api.entity.MobAiPause;
import rotp.core.subsystems.creature.CreatureOrderState;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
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
	private static final String WAS_INVISIBLE = "WasInvisible";
	private static final String WAS_NO_GRAVITY = "WasNoGravity";
	private static final String WAS_SILENT = "WasSilent";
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
		holdHidden(order, creature);
		if (creature.tickCount % TRIGGER_CHECK_INTERVAL == 0 && sprung(order, creature)) {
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
		if (!data.getBoolean(HIDDEN)) {
			data.putBoolean(HIDDEN, true);
			data.putBoolean(WAS_INVISIBLE, creature.isInvisible() && !creature.hasEffect(MobEffects.INVISIBILITY));
			data.putBoolean(WAS_NO_GRAVITY, creature.isNoGravity());
			data.putBoolean(WAS_SILENT, creature.isSilent());
		}
		creature.getNavigation().stop();
		creature.setTarget(null);
		creature.setAggressive(false);
		holdHidden(order, creature);
		CreatureOrderState state = CreatureOrderState.existing(creature);
		if (state != null) {
			state.setDisguised(true);
		}
	}

	private static void holdHidden(OrderContext order, Mob creature) {
		Vec3 place = hidePosition(order, creature);
		if (place != null) {
			creature.setPos(place.x, place.y, place.z);
		}
		creature.setDeltaMovement(Vec3.ZERO);
		creature.fallDistance = 0.0F;
		creature.setInvisible(true);
		creature.setNoGravity(true);
		creature.setSilent(true);
		creature.noPhysics = true;
		MobAiPause.pause(creature, 2);
	}

	private static void emerge(OrderContext order, Mob creature) {
		CompoundTag data = order.data();
		if (!data.getBoolean(HIDDEN)) {
			return;
		}
		data.putBoolean(HIDDEN, false);
		creature.noPhysics = false;
		creature.setInvisible(data.getBoolean(WAS_INVISIBLE) || creature.hasEffect(MobEffects.INVISIBILITY));
		creature.setNoGravity(data.getBoolean(WAS_NO_GRAVITY));
		creature.setSilent(data.getBoolean(WAS_SILENT));
		Vec3 out = freeSpot(order, creature);
		if (out != null) {
			creature.setPos(out.x, out.y, out.z);
		}
		if (MobAiPause.remainingTicks(creature) <= 2) {
			MobAiPause.end(creature);
		}
		CreatureOrderState state = CreatureOrderState.existing(creature);
		if (state != null) {
			state.setDisguised(false);
		}
	}

	private static boolean sprung(OrderContext order, Mob creature) {
		AABB place = placeBox(order);
		if (place == null) {
			return false;
		}
		AABB zone = place.inflate(CreatureDisguise.TRIGGER_RANGE);
		List<LivingEntity> near = creature.level().getEntitiesOfClass(LivingEntity.class, zone,
				other -> other != creature && other.isAlive() && !other.isSpectator());
		for (LivingEntity other : near) {
			if (other instanceof Player player) {
				if (!player.isCreative() && !CreatureBonds.relation(creature, player).isFriendly()) {
					return true;
				}
			}
			else if (other instanceof Mob mob) {
				Relation relation = CreatureBonds.relation(creature, mob);
				if (!relation.isFriendly() && (mob instanceof Enemy || relation == Relation.HOSTILE)) {
					return true;
				}
			}
		}
		return false;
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

	// inside the block (its bottom centre), or where the entity stands
	@Nullable
	private static Vec3 hidePosition(OrderContext order, Mob creature) {
		Entity entity = order.paramEntity();
		if (entity != null) {
			return entity.position();
		}
		BlockPos pos = order.param().shape() == OrderParam.Shape.POSITION ? blockOf(order) : null;
		return pos != null ? Vec3.atBottomCenterOf(pos) : null;
	}

	// out on top of the block or beside it, or beside the entity, wherever the creature fits
	@Nullable
	private static Vec3 freeSpot(OrderContext order, Mob creature) {
		Entity entity = order.paramEntity();
		BlockPos base = entity != null ? entity.blockPosition() : blockOf(order);
		if (base == null) {
			return null;
		}
		BlockPos[] candidates = entity != null
				? new BlockPos[] { base.north(), base.south(), base.east(), base.west(), base.above(), base }
				: new BlockPos[] { base.above(), base.north(), base.south(), base.east(), base.west(),
						base.north().east(), base.north().west(), base.south().east(), base.south().west() };
		for (BlockPos candidate : candidates) {
			Vec3 spot = Vec3.atBottomCenterOf(candidate);
			AABB box = creature.getDimensions(creature.getPose()).makeBoundingBox(spot);
			if (creature.level().noCollision(creature, box)) {
				return spot;
			}
		}
		return null;
	}
}
