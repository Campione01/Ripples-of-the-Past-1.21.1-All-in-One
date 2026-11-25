package rotp.core.api.creature;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.subsystems.creature.ActiveOrder;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.creature.orders.DisguiseOrder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;

/**
 * The Disguise order (偽裝埋伏, {@link CoreOrders#DISGUISE}), shared by every creature that can take orders: a creature
 * smaller than medium hides inside a block of any kind or a non-living entity, and comes out when a foe comes within
 * {@link #TRIGGER_RANGE} block, when its owner reveals it, or at the end of the order's time.
 */
public final class CreatureDisguise {
	/** How near to the hiding place a foe springs the disguise, in blocks. */
	public static final double TRIGGER_RANGE = 1.0D;

	/** A hiding place: a block, or an entity (by UUID, and its network id while it is loaded, else -1). */
	public record HidingPlace(@Nullable BlockPos block, @Nullable UUID entity, int entityId) {}

	private CreatureDisguise() {}

	/** Whether the entity is a creature hiding now (server). */
	public static boolean isDisguised(@Nullable Entity entity) {
		if (!(entity instanceof Mob mob)) {
			return false;
		}
		CreatureOrderState state = CreatureOrderState.existing(mob);
		return state != null && state.isDisguised();
	}

	/** Whether the creature is small enough to hide: smaller than medium. */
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

	/** Where the creature hides, or goes to hide, under its Disguise order; null without one. */
	@Nullable
	public static HidingPlace hidingPlace(Mob creature) {
		ActiveOrder order = disguiseOrder(creature);
		return order != null ? DisguiseOrder.hidingPlace(order) : null;
	}

	/** The owner's reveal: ends the creature's Disguise order; it comes out and acts by its rules. */
	public static boolean reveal(Mob creature) {
		return CreatureOrders.end(creature, CoreOrders.DISGUISE.getId(), OrderEndReason.CANCELLED) > 0;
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
