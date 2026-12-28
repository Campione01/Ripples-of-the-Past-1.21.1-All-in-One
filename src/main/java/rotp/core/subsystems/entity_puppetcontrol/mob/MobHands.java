package rotp.core.subsystems.entity_puppetcontrol.mob;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureTraits;
import rotp.core.api.entity.Humanoids;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.MobInvoker;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob.Gait;
import rotp.core.subsystems.entity_useitem.ServerSideLivingClick;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;

/** What a creature with hands does with them: it uses what it holds, doors and buttons, as a player's hands would. */
final class MobHands implements RightButtonWay {
	private static final double BLOCK_REACH_BLOCKS = Player.DEFAULT_BLOCK_INTERACTION_RANGE;
	private static final double BEING_REACH_BLOCKS = Player.DEFAULT_ENTITY_INTERACTION_RANGE;
	private static final double PICK_UP_REACH_BLOCKS = 3.0D;
	private static final double PICK_UP_MARGIN_BLOCKS = 0.5D;
	/** As often as a player who holds the button. */
	private static final int REPEAT_TICKS = 4;
	private static final int TOSSED_PICK_UP_DELAY_TICKS = 40;

	private final SteeredMob steered;
	private final Mob mob;
	@Nullable private final WitchPotionBar potions;
	private final boolean hasHands;

	MobHands(SteeredMob steered, @Nullable WitchPotionBar potions) {
		this.steered = steered;
		this.mob = steered.mob();
		this.potions = potions;
		this.hasHands = hasHands(steered);
	}

	private static boolean hasHands(SteeredMob steered) {
		Mob mob = steered.mob();
		// these two only have the measurements of somebody with hands
		if (mob instanceof Creeper || mob instanceof Breeze || steered.gaitOf(mob) == Gait.FLIES) {
			return false;
		}
		ServerLevel level = (ServerLevel) mob.level();
		return Humanoids.is(mob.getType(), level) || Humanoids.unclassifiedHostile(mob.getType(), level);
	}

	@Override
	public boolean press(@Nullable HitResult aimed) {
		return hasHands && (use(aimed != null ? aimed : inFront()) || takeUp());
	}

	@Override
	public void hold(int heldTicks) {
		if (heldTicks % REPEAT_TICKS == 0 && !mob.isUsingItem() && holdSomething()) {
			use(inFront());
		}
	}

	/** While its own way of fighting has nobody to fight, what it holds gets its turn; whether it did something. */
	boolean usesAgain(int heldTicks) {
		return hasHands && heldTicks % REPEAT_TICKS == 0 && holdSomething() && use(inFront());
	}

	@Override
	public void release(boolean acts) {
		if (acts) {
			ServerSideLivingClick.releaseUsingItem(mob, user());
		}
		mob.stopUsingItem();
	}

	private boolean holdSomething() {
		return !mob.getMainHandItem().isEmpty() || !mob.getOffhandItem().isEmpty();
	}

	@Nullable
	private ServerPlayer user() {
		return steered.guide() instanceof ServerPlayer player ? player : null;
	}

	private HitResult inFront() {
		HitResult hit = steered.crosshair().pick(BLOCK_REACH_BLOCKS, 0.0F, ClipContext.Block.OUTLINE);
		boolean outOfReach = hit instanceof EntityHitResult
				&& hit.getLocation().distanceToSqr(mob.getEyePosition()) > BEING_REACH_BLOCKS * BEING_REACH_BLOCKS;
		return outOfReach ? steered.crosshair().nothing(BLOCK_REACH_BLOCKS) : hit;
	}

	private boolean use(HitResult hit) {
		if (hit instanceof EntityHitResult being && !mayTouch(being.getEntity())) {
			return false;
		}
		ItemStack inMainHand = mob.getMainHandItem();
		Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
				worn.put(slot, mob.getItemBySlot(slot));
			}
		}
		boolean acted = ServerSideLivingClick.rightClick(mob, user(), hit, InteractionHand.MAIN_HAND, InteractionHand.OFF_HAND);
		EquipmentSlot hand = mob.getMainHandItem() != inMainHand ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		worn.forEach((slot, before) -> {
			if (mob.getItemBySlot(slot) != before) {
				exchangeDropChances(slot, hand);
			}
		});
		return acted;
	}

	/** What somebody gave it falls for certain when it dies, also from the slot it went to, and its own gear as rarely as before. */
	private void exchangeDropChances(EquipmentSlot one, EquipmentSlot other) {
		MobInvoker chances = (MobInvoker) mob;
		float chance = chances.callGetEquipmentDropChance(one);
		mob.setDropChance(one, chances.callGetEquipmentDropChance(other));
		mob.setDropChance(other, chance);
	}

	// a merchant would wait forever for somebody who is no player to end the trade
	private boolean mayTouch(Entity being) {
		return !(being instanceof Merchant) && !being.isPassengerOfSameVehicle(mob) && (holdSomething() || canGetOn(being));
	}

	private static boolean canGetOn(Entity being) {
		return being instanceof VehicleEntity || being instanceof AbstractHorse horse && horse.isTamed()
				|| being instanceof Saddleable mount && mount.isSaddled()
						&& being instanceof Mob animal && CreatureTraits.hasAll(CreatureTraits.of(animal), CreatureTraits.RIDEABLE);
	}

	// ---- items

	/** An empty main hand takes up what lies in front of it. */
	private boolean takeUp() {
		if (!mob.getMainHandItem().isEmpty()) {
			return false;
		}
		Vec3 eyes = mob.getEyePosition();
		Vec3 end = steered.crosshair().pick(PICK_UP_REACH_BLOCKS, 0.0F, ClipContext.Block.COLLIDER).getLocation();
		ItemEntity found = mob.level().getEntitiesOfClass(ItemEntity.class, new AABB(eyes, end).inflate(1.0D), item -> {
			AABB around = item.getBoundingBox().inflate(PICK_UP_MARGIN_BLOCKS);
			return mayTakeUp(item) && (around.contains(eyes) || around.clip(eyes, end).isPresent());
		}).stream().min(Comparator.comparingDouble(item -> item.distanceToSqr(end))).orElse(null);
		if (found == null) {
			return false;
		}
		ItemStack taken = found.getItem().copy();
		mob.onItemPickup(found);
		mob.take(found, taken.getCount());
		found.discard();
		mob.setItemSlot(EquipmentSlot.MAINHAND, taken);
		mob.setGuaranteedDrop(EquipmentSlot.MAINHAND);
		// whoever carries somebody's things must not vanish with them
		mob.setPersistenceRequired();
		mob.swing(InteractionHand.MAIN_HAND);
		return true;
	}

	private boolean mayTakeUp(ItemEntity item) {
		return item.isAlive() && !item.getItem().isEmpty() && !item.hasPickUpDelay()
				&& (item.getTarget() == null || item.getTarget().equals(steered.guide().getUUID()));
	}

	void swap() {
		if (!hasHands || isLent(mob.getMainHandItem())) {
			return;
		}
		LivingSwapItemsEvent.Hands change = CommonHooks.onLivingSwapHandItems(mob);
		if (change.isCanceled()) {
			return;
		}
		mob.stopUsingItem();
		mob.setItemSlot(EquipmentSlot.OFFHAND, change.getItemSwappedToOffHand());
		mob.setItemSlot(EquipmentSlot.MAINHAND, change.getItemSwappedToMainHand());
		exchangeDropChances(EquipmentSlot.OFFHAND, EquipmentSlot.MAINHAND);
	}

	/** Lets go of what the main hand, or the mouth of a creature without hands, holds. */
	void toss(boolean wholeStack) {
		ItemStack held = mob.getMainHandItem();
		if (held.isEmpty() || isLent(held)) {
			return;
		}
		float dropChance = ((MobInvoker) mob).callGetEquipmentDropChance(EquipmentSlot.MAINHAND);
		if (dropChance <= 0.0F) {
			steered.tellGuide("holds_fast");
			return;
		}
		ItemStack tossed = held.copyWithCount(wholeStack ? held.getCount() : 1);
		if (dropChance <= 1.0F) {
			wearLikeADeathDrop(tossed, mob.getRandom());
		}
		mob.stopUsingItem();
		if (throwAway(tossed)) {
			ItemStack left = held.copyWithCount(held.getCount() - tossed.getCount());
			mob.setItemSlot(EquipmentSlot.MAINHAND, left);
			mob.swing(InteractionHand.MAIN_HAND);
		}
	}

	private boolean isLent(ItemStack held) {
		return potions != null && potions.isLent(held);
	}

	/** What it came into the world with is as worn as if it had been killed for it (Mob.dropCustomDeathLoot). */
	private static void wearLikeADeathDrop(ItemStack gear, RandomSource random) {
		if (gear.isDamageableItem()) {
			int mostDamage = gear.getMaxDamage();
			gear.setDamageValue(mostDamage - random.nextInt(1 + random.nextInt(Math.max(mostDamage - 3, 1))));
		}
	}

	private boolean throwAway(ItemStack stack) {
		Vec3 look = steered.crosshair().look();
		ItemEntity item = new ItemEntity(mob.level(), mob.getX(), mob.getEyeY() - 0.3D, mob.getZ(), stack);
		item.setPickUpDelay(TOSSED_PICK_UP_DELAY_TICKS);
		item.setThrower(mob);
		item.setDeltaMovement(look.scale(0.3D).add(0.0D, 0.1D, 0.0D));
		return mob.level().addFreshEntity(item);
	}
}
