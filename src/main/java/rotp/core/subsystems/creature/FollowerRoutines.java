package rotp.core.subsystems.creature;

import java.util.List;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.Directive;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.FollowerSettings;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.TargetDirective;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.creature.orders.OwnerThreats;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * What a follower's settings make it do, under every order (ControlBand.ROUTINE), looked at on the follower's own tick
 * only, every {@link #INTERVAL} ticks: gather the drops near it into its backpack (PICKUP: one small box every
 * {@link #PICKUP_INTERVAL} ticks), follow its owner, take on his foes near him (FIGHT). Its profile's FollowerRules give
 * the numbers. Nothing runs for a creature without settings.
 */
@ApiStatus.Internal
public final class FollowerRoutines {
	public static final ResourceLocation KEY = JojoMod.resLoc("follower_routine");
	public static final int INTERVAL = 10;
	public static final int PICKUP_INTERVAL = 20;
	public static final double PICKUP_REACH = 1.5D;

	private FollowerRoutines() {}

	static void tick(Mob creature) {
		FollowerSettings settings = FollowerSettings.existing(creature);
		if (settings == null) {
			return;
		}
		int phase = creature.tickCount + creature.getId();
		if (phase % INTERVAL != 0) {
			return;
		}
		Bond bond = CreatureBonds.bondOf(creature);
		if (bond == null || !bond.owner().equals(settings.owner()) || settings.isDefault() || CreatureHiding.isHeld(creature)
				|| !(creature.level() instanceof ServerLevel level)) {
			release(settings);
			return;
		}
		FollowerRules rules = settings.rules();
		LivingEntity owner = CreatureBonds.ownerEntity(level, bond.owner());
		boolean ownerHere = owner != null && owner.level() == level;
		boolean fight = settings.mode() == FollowerMode.FIGHT && rules.fight() && ownerHere;
		Directive move = null;
		if (settings.mode() == FollowerMode.PICKUP && rules.pickup() && CreatureBackpacks.has(creature)) {
			ItemEntity drop = phase % PICKUP_INTERVAL == 0 ? collectAndFind(creature, rules.pickupRadius())
					: heldDrop(creature, settings, rules.pickupRadius());
			settings.setPickupTarget(drop);
			if (drop != null) {
				move = MoveDirective.to(drop.position(), 1.1D, 0.5D);
			}
		}
		else {
			settings.setPickupTarget(null);
		}
		if (move == null && settings.follow() && rules.follow() && ownerHere) {
			MoveDirective follow = MoveDirective.follow(owner, 1.1D, rules.followNear(), rules.followFar());
			move = fight ? follow.withEngageRadius(rules.fightRadius()) : follow;
		}
		settings.setMoveHandle(request(creature, settings.moveHandle(), ControlSlot.MOVE, move));
		LivingEntity foe = fight ? OwnerThreats.nearest(creature, owner, bond.owner(), rules.fightRadius()) : null;
		settings.setTargetHandle(request(creature, settings.targetHandle(), ControlSlot.TARGET,
				foe != null ? TargetDirective.of(foe) : null));
	}

	/** Lets go of everything the routine asks of the creature now (its settings were cleared, or it was handed over). */
	public static void stop(Mob creature) {
		FollowerSettings settings = FollowerSettings.existing(creature);
		if (settings != null) {
			release(settings);
			settings.setPickupTarget(null);
		}
	}

	@Nullable
	private static ControlHandle request(Mob creature, @Nullable ControlHandle held, ControlSlot slot, @Nullable Directive directive) {
		if (directive == null) {
			if (held != null) {
				held.release();
			}
			return null;
		}
		if (held != null && held.isLive()) {
			// a new directive object makes the move goal path again at once: only for a real change
			if (!same(held.directive(), directive)) {
				held.update(directive);
			}
			return held;
		}
		return MobControl.request(creature, slot, ControlBand.ROUTINE, directive, KEY);
	}

	static boolean same(Directive held, Directive wanted) {
		if (held instanceof MoveDirective a && wanted instanceof MoveDirective b) {
			if (a.kind() != b.kind() || a.near() != b.near() || a.far() != b.far() || a.speed() != b.speed()
					|| a.engageRadius() != b.engageRadius()) {
				return false;
			}
			if (a.kind() == MoveDirective.Kind.FOLLOW) {
				return a.entity() != null && a.entity() == b.entity();
			}
			return a.anchor() != null && b.anchor() != null && a.anchor().distanceToSqr(b.anchor()) < 1.0D;
		}
		if (held instanceof TargetDirective a && wanted instanceof TargetDirective b) {
			return a.target() != null && a.target() == b.target();
		}
		return false;
	}

	private static void release(FollowerSettings settings) {
		if (settings.moveHandle() != null) {
			settings.moveHandle().release();
			settings.setMoveHandle(null);
		}
		if (settings.targetHandle() != null) {
			settings.targetHandle().release();
			settings.setTargetHandle(null);
		}
	}

	// between two looks it keeps going to the drop it chose, while that drop still lies in reach
	@Nullable
	private static ItemEntity heldDrop(Mob creature, FollowerSettings settings, double radius) {
		ItemEntity drop = settings.pickupTarget();
		double reach = radius + 2.0D;
		return drop != null && drop.isAlive() && drop.level() == creature.level()
				&& drop.distanceToSqr(creature) <= reach * reach ? drop : null;
	}

	/** Takes what lies within reach into the backpack, then names the nearest drop that still fits (one box query). */
	@Nullable
	static ItemEntity collectAndFind(Mob creature, double radius) {
		Container backpack = CreatureBackpacks.items(creature);
		AABB box = creature.getBoundingBox().inflate(radius, 2.0D, radius);
		List<ItemEntity> drops = creature.level().getEntitiesOfClass(ItemEntity.class, box,
				drop -> drop.isAlive() && !drop.hasPickUpDelay());
		ItemEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (ItemEntity drop : drops) {
			if (!fits(backpack, drop.getItem())) {
				continue;
			}
			double distance = drop.distanceToSqr(creature);
			if (distance <= PICKUP_REACH * PICKUP_REACH) {
				take(creature, backpack, drop);
			}
			else if (distance < best) {
				best = distance;
				nearest = drop;
			}
		}
		return nearest;
	}

	private static void take(Mob creature, Container backpack, ItemEntity drop) {
		ItemStack stack = drop.getItem();
		int before = stack.getCount();
		ItemStack left = backpack instanceof SimpleContainer simple ? simple.addItem(stack.copy()) : stack.copy();
		int taken = before - left.getCount();
		if (taken <= 0) {
			return;
		}
		creature.take(drop, taken);
		if (left.isEmpty()) {
			drop.discard();
		}
		else {
			drop.setItem(left);
		}
	}

	private static boolean fits(Container backpack, ItemStack stack) {
		return backpack instanceof SimpleContainer simple && simple.canAddItem(stack);
	}
}
