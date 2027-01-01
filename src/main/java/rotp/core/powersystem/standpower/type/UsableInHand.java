package rotp.core.powersystem.standpower.type;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.creature.AnswersUsersHand;
import rotp.core.api.creature.HandAnswers;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.abilities.HamonRopeTrapAbility;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.init.ModBlockTags;
import rotp.core.mrpresident.CocoJumboTurtleEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HasCustomInventoryScreen;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * The right clicks the arms' mode leaves to the player: with an item in either hand that has a use of its own (owner, R778
 * #808: food, a shield, a bow, a potion, a block), and at a block that answers a hand (#819: a door, a chest, a button, a
 * lever), whatever mod they are from; likewise at a trader or teacher, a mount, a boat, an armour stand or the user's own pet,
 * and with a plain item at whatever takes it: wheat at a cow, a lead at an animal, a key at a vault.
 * With any bar open, a move that is refused says nothing over a click such an item takes (InputHandler#isLeftToItemInHand).
 * No client class here, so server gametests can run it.
 */
public final class UsableInHand {
	private static final ClassValue<Boolean> USED_IN_THE_AIR = overrides(Item.class, "use", Level.class, Player.class, InteractionHand.class);
	private static final ClassValue<Boolean> USED_ON_BLOCKS = overrides(Item.class, "useOn", UseOnContext.class);
	private static final ClassValue<Boolean> USED_ON_MOBS = overrides(Item.class, "interactLivingEntity",
			ItemStack.class, Player.class, LivingEntity.class, InteractionHand.class);
	private static final ClassValue<Boolean> THING_ANSWERS = overrides(Entity.class, "interact", Player.class, InteractionHand.class);
	private static final ClassValue<Boolean> THING_ANSWERS_AT_A_POINT = overrides(Entity.class, "interactAt",
			Player.class, Vec3.class, InteractionHand.class);
	private static final ClassValue<Boolean> ANSWERS_A_HAND = blockOverrides("useWithoutItem", 5, type -> true);
	/**
	 * Other mods' blocks that look at the item, and the core's and its add-ons'; the game asks them with an empty hand too, and
	 * a board or depot then gives back what lies on it. Of the game's own only the vault takes an item without a use of its
	 * own: the others would keep the click from the arms for nothing, a pumpkin with a sword.
	 */
	private static final ClassValue<Boolean> LOOKS_AT_THE_ITEM = blockOverrides("useItemOn", 7,
			type -> !type.getName().startsWith("net.minecraft."));

	private UsableInHand() {}

	/** @param aim what the user has under the crosshair in reach, null for nothing */
	public static boolean takesRightClick(LivingEntity user, @Nullable HitResult aim) {
		if (aim instanceof EntityHitResult met && met.getEntity() instanceof Creeper creeper && creeper.getSwellDir() > 0) {
			// about to go off: it is struck, not lit
			return hasUse(user, HitResult.Type.ENTITY);
		}
		return itemTakesRightClick(user, aim)
				|| aim instanceof BlockHitResult block && aim.getType() == HitResult.Type.BLOCK
						&& (answersAHand(user, user.level().getBlockState(block.getBlockPos())) || tiesALead(user, block.getBlockPos()))
				|| aim instanceof EntityHitResult met && answersAHand(user, met.getEntity());
	}

	/**
	 * Whether the click is for an item in either hand: it has a use of its own, or what is aimed at takes it.
	 *
	 * @param aim as for {@link #takesRightClick}
	 */
	public static boolean itemTakesRightClick(LivingEntity user, @Nullable HitResult aim) {
		return hasUse(user, aim != null ? aim.getType() : HitResult.Type.MISS)
				|| aim instanceof EntityHitResult met && takesFromAHand(user, met.getEntity())
				|| aim instanceof BlockHitResult block && aim.getType() == HitResult.Type.BLOCK
						&& takesFromAHand(user, user.level().getBlockState(block.getBlockPos()));
	}

	private static boolean takesFromAHand(LivingEntity user, Entity target) {
		return target.isAlive() && (takes(target, user.getMainHandItem()) || takes(target, user.getOffhandItem()))
				&& !attacks(target, user, isOwnPet(user, target));
	}

	/**
	 * The game asks no creature in general what it takes but for the food of animals and the lead, so the rest is what its own
	 * creatures do in mobInteract with items that have no use themselves ({@link #hasUse}). An enemy too: it is not struck for
	 * the thing one holds out to it, unless it is after the user.
	 */
	private static boolean takes(Entity target, ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (target instanceof Animal animal && animal.isFood(stack)
				|| stack.is(Items.LEAD) && target instanceof Leashable led && led.canHaveALeashAttachedToIt()) {
			return true;
		}
		return switch (target) {
			case Wolf wolf -> stack.is(Items.BONE) && !wolf.isTame() && !wolf.isAngry();
			case Parrot parrot -> stack.is(ItemTags.PARROT_FOOD) && !parrot.isTame();
			case MushroomCow cow -> stack.is(Items.BOWL) && !cow.isBaby()
					|| stack.is(ItemTags.SMALL_FLOWERS) && cow.getVariant() == MushroomCow.MushroomType.BROWN;
			case Tadpole tadpole -> stack.is(ItemTags.FROG_FOOD);
			case Allay allay -> !allay.hasItemInHand() || stack.is(Items.AMETHYST_SHARD) && allay.isDancing();
			case IronGolem golem -> stack.is(Items.IRON_INGOT) && golem.getHealth() < golem.getMaxHealth();
			case Creeper creeper -> stack.is(ItemTags.CREEPER_IGNITERS);
			case Piglin piglin -> stack.isPiglinCurrency() && piglin.isAdult();
			default -> false;
		};
	}

	private static boolean takesFromAHand(LivingEntity user, BlockState state) {
		boolean emptyHanded = user.getMainHandItem().isEmpty() && user.getOffhandItem().isEmpty();
		Block block = state.getBlock();
		return !emptyHanded && !user.isShiftKeyDown() && (LOOKS_AT_THE_ITEM.get(block.getClass())
				|| block instanceof VaultBlock && state.getValue(VaultBlock.STATE) == VaultState.ACTIVE);
	}

	/**
	 * Whether a right click with an empty hand trades with it, learns from it, mounts it, opens it, dresses it, unties it, has
	 * it sit, picks it up or takes back what it carries (R778 #851). Asked by what it is, so for other mods' creatures too:
	 * nearly every animal has a use of its own for some item, and for an empty hand none, so there the arms strike. They
	 * always do at an enemy, but for a zombie of the user's own, and at whoever attacks the user.
	 */
	public static boolean answersAHand(LivingEntity user, Entity target) {
		boolean ownZombie = target instanceof HungryZombieEntity zombie && zombie.isEntityOwner(user);
		if (!target.isAlive() || target instanceof Enemy && !ownZombie) {
			return false;
		}
		boolean ownPet = isOwnPet(user, target) || target instanceof AnswersUsersHand creature && creature.answersHandOf(user);
		return (ownPet || user instanceof Player player
						&& (HandAnswers.answers(player, target) || PillarmanData.eatsPrimedTnt(player, target))
				|| target instanceof ContainerEntity || target instanceof VehicleEntity
				|| target instanceof Allay allay && allay.hasItemInHand() && user.getMainHandItem().isEmpty()
				|| target instanceof CocoJumboTurtleEntity turtle && turtle.isPickedUpBy(user)
				|| target instanceof MenuProvider || isThingForAHand(target, user)
				|| target instanceof Leashable led && led.getLeashHolder() == user
				|| tradesOrCarries(target)) && !attacks(target, user, ownPet || ownZombie);
	}

	/**
	 * A thing, no creature, that has an answer of its own to a hand: an armour stand, an item frame, a glider. What somebody
	 * sent out answers neither as another's shot nor while it is closed round somebody, as a bubble is.
	 */
	private static boolean isThingForAHand(Entity target, LivingEntity user) {
		// a part is its creature, and every creature has an answer of its own to some item
		return !(target instanceof Mob || target instanceof Player || target instanceof PartEntity<?>)
				&& (THING_ANSWERS.get(target.getClass()) || THING_ANSWERS_AT_A_POINT.get(target.getClass()))
				&& !(target instanceof Projectile shot && shot.getOwner() != user)
				&& !(target instanceof TraceableEntity && isClosedRoundSomebody(target));
	}

	/** Told by their middles, for a client is not told who is inside: a bubble is carried along with them. */
	private static boolean isClosedRoundSomebody(Entity thing) {
		Vec3 middle = thing.getBoundingBox().getCenter();
		return !thing.level().getEntitiesOfClass(LivingEntity.class, thing.getBoundingBox(),
				being -> being.getBoundingBox().getCenter().closerThan(middle, thing.getBbWidth() / 4)).isEmpty();
	}

	private static boolean isOwnPet(LivingEntity user, Entity target) {
		return target instanceof OwnableEntity pet && user.getUUID().equals(pet.getOwnerUUID());
	}

	private static boolean tradesOrCarries(Entity target) {
		return !(target instanceof LivingEntity living && living.isBaby())
				&& (target instanceof Merchant || target instanceof Npc || target instanceof HasCustomInventoryScreen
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

	/**
	 * Whether a right click opens or works this block. Sneaking with something in a hand passes it by, as in vanilla. A fence,
	 * which only ties leads, is asked for with its place ({@link #takesRightClick}).
	 */
	public static boolean answersAHand(LivingEntity user, BlockState state) {
		Block block = state.getBlock();
		// an iron door or trapdoor does not open for a hand; a lit candle goes out for an empty one
		return user instanceof Player player && HamonRopeTrapAbility.answersAHand(player, state)
				|| !passesBlocksBy(user) && (ANSWERS_A_HAND.get(block.getClass()) && !(block instanceof FenceBlock)
				&& !(block instanceof DoorBlock door && !door.type().canOpenByHand()) && block != Blocks.IRON_TRAPDOOR
				|| LOOKS_AT_THE_ITEM.get(block.getClass())
				|| state.is(ModBlockTags.ANSWERS_AN_EMPTY_HAND) && user.getMainHandItem().isEmpty() && !user.isShiftKeyDown()
				|| block instanceof CandleBlock && state.getValue(CandleBlock.LIT)
						&& (user.getMainHandItem().isEmpty() || user.getOffhandItem().isEmpty()));
	}

	private static boolean passesBlocksBy(LivingEntity user) {
		return user.isShiftKeyDown() && !(user.getMainHandItem().isEmpty() && user.getOffhandItem().isEmpty());
	}

	/** Whether it is a fence and the user leads somebody near enough to be tied to it, as the game looks for them. */
	private static boolean tiesALead(LivingEntity user, BlockPos pos) {
		return user.level().getBlockState(pos).getBlock() instanceof FenceBlock && !passesBlocksBy(user)
				&& !LeadItem.leashableInArea(user.level(), pos, led -> led.getLeashHolder() == user).isEmpty();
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

	private static ClassValue<Boolean> overrides(Class<?> base, String method, Class<?>... parameters) {
		return classValue(type -> {
			try {
				return type.getMethod(method, parameters).getDeclaringClass() != base;
			}
			catch (NoSuchMethodException e) {
				throw new IllegalStateException(base.getSimpleName() + " has no " + method, e);
			}
		});
	}

	private static ClassValue<Boolean> blockOverrides(String method, int parameters, Predicate<Class<?>> by) {
		return classValue(block -> {
			// protected, so not among getMethod's
			for (Class<?> type = block; type != null && type != BlockBehaviour.class; type = type.getSuperclass()) {
				for (var declared : type.getDeclaredMethods()) {
					if (declared.getName().equals(method) && declared.getParameterCount() == parameters && by.test(type)) {
						return true;
					}
				}
			}
			return false;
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
