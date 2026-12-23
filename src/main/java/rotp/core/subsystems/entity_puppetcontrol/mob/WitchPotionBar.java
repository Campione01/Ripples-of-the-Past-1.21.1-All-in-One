package rotp.core.subsystems.entity_puppetcontrol.mob;

import javax.annotation.Nullable;

import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.MobInvoker;
import rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors.RangedAttackGoalAccessor;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;

/**
 * The potions a witch always has about her, drunk or thrown with the right button. The one in her hand is only lent to her:
 * it never leaves her as an item, and what is really hers makes room for it unharmed.
 */
final class WitchPotionBar implements RightButtonWay {
	private static final float THROW_SPEED = 0.9F;
	private static final float THROW_UPWARD_DEGREES = -20.0F;
	private static final int REST_TICKS = 60;

	private final SteeredMob steered;
	private final Witch witch;
	private final MobButtons buttons;
	private ItemStack lent = ItemStack.EMPTY;
	private float ownDropChance;

	WitchPotionBar(SteeredMob steered, Witch witch, MobButtons buttons) {
		this.steered = steered;
		this.witch = witch;
		this.buttons = buttons;
	}

	boolean isLent(ItemStack held) {
		return !held.isEmpty() && held == lent;
	}

	void pick(int slotNumber) {
		takeBack();
		ItemStack potion = WitchPotions.inSlot(slotNumber);
		if (potion.isEmpty() || !makeRoom()) {
			return;
		}
		ownDropChance = ((MobInvoker) witch).callGetEquipmentDropChance(EquipmentSlot.MAINHAND);
		lent = potion;
		witch.setItemSlot(EquipmentSlot.MAINHAND, potion);
		// saved in between, it still never becomes loot
		witch.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	void takeBack() {
		if (isLent(witch.getMainHandItem())) {
			witch.stopUsingItem();
			witch.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			witch.setDropChance(EquipmentSlot.MAINHAND, ownDropChance);
		}
		lent = ItemStack.EMPTY;
	}

	private boolean makeRoom() {
		ItemStack own = witch.getMainHandItem();
		if (own.isEmpty()) {
			return true;
		}
		witch.stopUsingItem();
		if (witch.getOffhandItem().isEmpty()) {
			float dropChance = ((MobInvoker) witch).callGetEquipmentDropChance(EquipmentSlot.MAINHAND);
			witch.setItemSlot(EquipmentSlot.OFFHAND, own);
			witch.setDropChance(EquipmentSlot.OFFHAND, dropChance);
		}
		else if (witch.spawnAtLocation(own) == null) {
			return false;
		}
		witch.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		return true;
	}

	@Override
	public boolean press(@Nullable HitResult aimed) {
		if (!isLent(witch.getMainHandItem())) {
			return false;
		}
		useIt();
		return true;
	}

	@Override
	public void hold(int heldTicks) {
		if (isLent(witch.getMainHandItem())) {
			useIt();
		}
	}

	@Override
	public void release(boolean acts) {
		witch.stopUsingItem();
	}

	private void useIt() {
		if (witch.getMainHandItem().is(Items.SPLASH_POTION)) {
			if (!buttons.restsRight()) {
				throwIt();
			}
		}
		else if (!witch.isUsingItem()) {
			witch.startUsingItem(InteractionHand.MAIN_HAND);
		}
	}

	private void throwIt() {
		ThrownPotion thrown = new ThrownPotion(witch.level(), witch);
		thrown.setItem(lent.copy());
		thrown.shootFromRotation(witch, steered.xRot(), steered.yRot(), THROW_UPWARD_DEGREES, THROW_SPEED, 1.0F);
		witch.level().addFreshEntity(thrown);
		if (!witch.isSilent()) {
			witch.level().playSound(null, witch.getX(), witch.getY(), witch.getZ(), SoundEvents.WITCH_THROW,
					witch.getSoundSource(), 1.0F, 0.8F + witch.getRandom().nextFloat() * 0.4F);
		}
		witch.swing(InteractionHand.MAIN_HAND);
		buttons.restAfterRight(steered.goalsOf(RangedAttackGoal.class).stream().map(RangedAttackGoalAccessor.class::cast)
				.mapToInt(rhythm -> (rhythm.getAttackIntervalMin() + rhythm.getAttackIntervalMax()) / 2)
				.findFirst().orElse(REST_TICKS));
	}
}
