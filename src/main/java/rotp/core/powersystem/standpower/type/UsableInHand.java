package rotp.core.powersystem.standpower.type;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HasCustomInventoryScreen;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * The right clicks the arms' mode leaves to the player: with an item in either hand that has a use of its own (owner, R778
 * #808: food, a shield, a bow, a potion, a block), and at a block that answers a hand (#819: a door, a chest, a button, a
 * lever), whatever mod they are from; likewise at a trader, a mount, a boat, an armour stand or the user's own pet.
 * With any bar open, a move that is refused says nothing over a click such an item takes (InputHandler#isLeftToItemInHand).
 * No client class here, so server gametests can run it.
 */
public final class UsableInHand {
	private static final ClassValue<Boolean> USED_IN_THE_AIR = itemOverrides("use", Level.class, Player.class, InteractionHand.class);
	private static final ClassValue<Boolean> USED_ON_BLOCKS = itemOverrides("useOn", UseOnContext.class);
	private static final ClassValue<Boolean> USED_ON_MOBS = itemOverrides("interactLivingEntity",
			ItemStack.class, Player.class, LivingEntity.class, InteractionHand.class);
	private static final ClassValue<Boolean> ANSWERS_A_HAND = classValue(block -> {
		// protected, so not among getMethod's
		for (Class<?> type = block; type != null && type != BlockBehaviour.class; type = type.getSuperclass()) {
			for (var method : type.getDeclaredMethods()) {
				if (method.getName().equals("useWithoutItem") && method.getParameterCount() == 5) {
					return true;
				}
			}
		}
		return false;
	});

	private UsableInHand() {}

	/** @param aim what the user has under the crosshair in reach, null for nothing */
	public static boolean takesRightClick(LivingEntity user, @Nullable HitResult aim) {
		return hasUse(user, aim != null ? aim.getType() : HitResult.Type.MISS)
				|| aim instanceof BlockHitResult block && aim.getType() == HitResult.Type.BLOCK
						&& answersAHand(user, user.level().getBlockState(block.getBlockPos()))
				|| aim instanceof EntityHitResult met && answersAHand(user, met.getEntity());
	}

	/**
	 * Whether a right click with an empty hand trades with it, mounts it, opens it, dresses it, unties it or has it sit (agy,
	 * R778 #851). Asked by what it is, so for other mods' creatures too: nearly every animal has a use of its own for some
	 * item, and for an empty hand none, so there the arms strike. They always do at an enemy and at whoever attacks the user.
	 */
	public static boolean answersAHand(LivingEntity user, Entity target) {
		if (!target.isAlive() || target instanceof Enemy) {
			return false;
		}
		boolean ownPet = target instanceof OwnableEntity pet && user.getUUID().equals(pet.getOwnerUUID());
		return (ownPet || target instanceof ContainerEntity || target instanceof VehicleEntity
				|| target instanceof ArmorStand || target instanceof ItemFrame || target instanceof LeashFenceKnotEntity
				|| target instanceof Interaction || target instanceof MenuProvider
				|| target instanceof Leashable led && led.getLeashHolder() == user
				|| tradesOrCarries(target)) && !attacks(target, user, ownPet);
	}

	private static boolean tradesOrCarries(Entity target) {
		return !(target instanceof LivingEntity living && living.isBaby())
				&& (target instanceof Merchant || target instanceof HasCustomInventoryScreen
						|| target instanceof Saddleable mount && mount.isSaddled());
	}

	private static boolean attacks(Entity target, LivingEntity user, boolean ownPet) {
		if (!(target instanceof LivingEntity)) {
			return false;
		}
		DamageSource lastHurt = user.getLastDamageSource();
		// a client is not told whom a mob is after, only that it is after somebody: a pet of the user's own is not after them
		return lastHurt != null && lastHurt.getEntity() == target
				|| target instanceof Mob mob && (mob.getTarget() == user || mob.isAggressive() && !ownPet);
	}

	/** @param aimedAt a block or a name tag has a use only there */
	public static boolean hasUse(LivingEntity user, HitResult.Type aimedAt) {
		return hasUse(user.getMainHandItem(), user, aimedAt) || hasUse(user.getOffhandItem(), user, aimedAt);
	}

	/** Whether a right click opens or works this block. Sneaking with something in a hand passes it by, as in vanilla. */
	public static boolean answersAHand(LivingEntity user, BlockState state) {
		boolean passedBy = user.isShiftKeyDown() && !(user.getMainHandItem().isEmpty() && user.getOffhandItem().isEmpty());
		Block block = state.getBlock();
		// a fence only ties leads, and an iron door does not open for a hand
		return !passedBy && ANSWERS_A_HAND.get(block.getClass()) && !(block instanceof FenceBlock)
				&& !(block instanceof DoorBlock door && !door.type().canOpenByHand());
	}

	private static boolean hasUse(ItemStack stack, LivingEntity user, HitResult.Type aimedAt) {
		if (stack.isEmpty()) {
			return false;
		}
		Class<?> item = stack.getItem().getClass();
		return stack.getUseDuration(user) > 0 || stack.getUseAnimation() != UseAnim.NONE || USED_IN_THE_AIR.get(item)
				|| aimedAt == HitResult.Type.BLOCK && USED_ON_BLOCKS.get(item)
				|| aimedAt == HitResult.Type.ENTITY && USED_ON_MOBS.get(item);
	}

	private static ClassValue<Boolean> itemOverrides(String method, Class<?>... parameters) {
		return classValue(item -> {
			try {
				return item.getMethod(method, parameters).getDeclaringClass() != Item.class;
			}
			catch (NoSuchMethodException e) {
				throw new IllegalStateException("Item has no " + method, e);
			}
		});
	}

	private static ClassValue<Boolean> classValue(Predicate<Class<?>> test) {
		return new ClassValue<>() {
			@Override
			protected Boolean computeValue(Class<?> type) {
				try {
					return test.test(type);
				}
				catch (IllegalStateException | LinkageError e) {
					// a class that cannot be looked into keeps its click, as without the Stand; computed once a class
					JojoMod.getLogger().warn("Cannot tell whether {} answers a right click", type.getName(), e);
					return true;
				}
			}
		};
	}
}
