package rotp.core.api.creature;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.subsystems.creature.ActiveOrder;
import rotp.core.subsystems.creature.CreatureHiding;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.creature.orders.DisguiseOrder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Hiding inside a block or a non-living entity. The Disguise order ({@link CoreOrders#DISGUISE}), shared by every
 * creature that can take orders: a creature smaller than medium hides there, and comes out when a foe comes within
 * {@link #TRIGGER_RANGE} block, when its owner reveals it, or at the end of the order's time. The hold under it
 * ({@link #hold}, {@link #release}) is open to add-ons' own orders, with their own size rules.
 */
public final class CreatureDisguise {
	/** How near to the hiding place a foe springs the disguise, in blocks. */
	public static final double TRIGGER_RANGE = 1.0D;

	/** A hiding place: a block, or an entity (by UUID, and its network id while it is loaded, else -1). */
	public record HidingPlace(@Nullable BlockPos block, @Nullable UUID entity, int entityId) {}

	private CreatureDisguise() {}

	/** Whether the entity is a creature hiding now, under the Disguise order or held by an add-on (server). */
	public static boolean isDisguised(@Nullable Entity entity) {
		return entity instanceof Mob mob && CreatureHiding.isHeld(mob);
	}

	/** Whether the creature is small enough for the core's Disguise order: smaller than medium. */
	public static boolean fits(Mob creature) {
		return CreatureSize.of(creature).isBelowMedium();
	}

	/** A block of any kind but air. */
	public static boolean canHideAt(Level level, @Nullable BlockPos pos) {
		return pos != null && level.isLoaded(pos) && !level.getBlockState(pos).isAir();
	}

	/** A non-living entity: an armour stand, a minecart, a boat, a seat; not a creature, a projectile, an item or an orb. */
	public static boolean canHideIn(Entity entity) {
		return entity.isAlive() && (entity instanceof ArmorStand || !(entity instanceof LivingEntity))
				&& !(entity instanceof Projectile) && !(entity instanceof ItemEntity) && !(entity instanceof ExperienceOrb);
	}

	/**
	 * Holds the creature hidden inside a block (any kind but air) until {@link #release}: unseen, silent, its AI held, no
	 * gravity and no collision, never picked as a target and never hurt (but by what bypasses invulnerability), shown to
	 * its owner as its icon over the place; a reload or a server restart keeps it so. No size rule here: an add-on's
	 * order applies its own. It comes out by itself only when the block is broken or replaced
	 * ({@link CreatureHideEvent.Released}, PLACE_LOST). Server only.
	 *
	 * @return whether it is held now (false for air, an unloaded block, or on the client)
	 */
	public static boolean hold(Mob creature, BlockPos block) {
		return canHideAt(creature.level(), block) && CreatureHiding.hold(creature, block, null);
	}

	/** As {@link #hold(Mob, BlockPos)}, inside a non-living entity ({@link #canHideIn}), moving with it. */
	public static boolean hold(Mob creature, Entity in) {
		return canHideIn(in) && in.level() == creature.level() && CreatureHiding.hold(creature, null, in);
	}

	/** Lets a held creature out beside its place, as it was before (seen, sound, gravity, AI); false when not held. */
	public static boolean release(Mob creature) {
		return CreatureHiding.release(creature, CreatureHideEvent.Reason.RELEASED);
	}

	/** Whether the creature is held hidden now (server). */
	public static boolean isHeld(Mob creature) {
		return CreatureHiding.isHeld(creature);
	}

	/**
	 * Whether a foe is within {@link #TRIGGER_RANGE} block of where the creature hides: a player who is no friend (not
	 * creative), a monster or a HOSTILE mob. What springs the core's Disguise; an add-on's order may use it as well. One
	 * box query; false when it does not hide.
	 */
	public static boolean foeNear(Mob creature) {
		AABB place = placeBox(creature);
		if (place == null) {
			return false;
		}
		List<LivingEntity> near = creature.level().getEntitiesOfClass(LivingEntity.class, place.inflate(TRIGGER_RANGE),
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

	/** Where the creature hides, or goes to hide under its Disguise order; null when neither. */
	@Nullable
	public static HidingPlace hidingPlace(Mob creature) {
		CreatureHiding hiding = CreatureHiding.existing(creature);
		HidingPlace held = hiding != null ? hiding.place(creature) : null;
		if (held != null) {
			return held;
		}
		ActiveOrder order = disguiseOrder(creature);
		return order != null ? DisguiseOrder.hidingPlace(order) : null;
	}

	/** The owner's reveal: ends the creature's Disguise order; it comes out and acts by its rules. */
	public static boolean reveal(Mob creature) {
		return CreatureOrders.end(creature, CoreOrders.DISGUISE.getId(), OrderEndReason.CANCELLED) > 0;
	}

	@Nullable
	private static AABB placeBox(Mob creature) {
		HidingPlace place = hidingPlace(creature);
		if (place == null) {
			return null;
		}
		if (place.entity() != null) {
			Entity entity = creature.level() instanceof ServerLevel level ? level.getEntity(place.entity()) : null;
			return entity != null ? entity.getBoundingBox() : null;
		}
		return place.block() != null ? new AABB(place.block()) : null;
	}

	@Nullable
	private static ActiveOrder disguiseOrder(Mob creature) {
		CreatureOrderState state = CreatureOrderState.existing(creature);
		if (state == null) {
			return null;
		}
		for (ActiveOrder order : state.orders()) {
			if (order.type() == CoreOrders.DISGUISE.get()) {
				return order;
			}
		}
		return null;
	}
}
