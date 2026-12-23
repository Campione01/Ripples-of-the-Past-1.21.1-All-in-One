package rotp.core.subsystems.entity_externalcontainer._stand.input;

import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.stand.StandItemSwapEvent;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.MathUtil;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class StandItemInput {

	public enum Action {
		DROP,
		DROP_FULL_STACK,
		SWAP_HANDS,
		SWAP_USER_AND_STAND
	}

	/**
	 * Whether the key a player binds for tossing or swapping the Stand's items acts on a press. Outside manual control it
	 * asks for the hands the vanilla key would act on to be empty, so that key can also be the vanilla one; under manual
	 * control the vanilla key already acts on the Stand, so a press of that same key must not act twice.
	 */
	public static boolean ownKeyActs(Action action, boolean manualControl, boolean sameAsVanillaKey,
			boolean standHoldsAnItem, boolean mainHandEmpty, boolean offHandEmpty) {
		if (!standHoldsAnItem) {
			return false;
		}
		if (manualControl) {
			return !sameAsVanillaKey;
		}
		return mainHandEmpty && (action != Action.SWAP_HANDS || offHandEmpty);
	}

	public static void handlePacket(Action action, StandEntity standEntity, LivingEntity user) {
		if (!standEntity.isAlive()) return;
		boolean mainLocked = StandHeldItemLocks.isLocked(standEntity, InteractionHand.MAIN_HAND);
		boolean offLocked = StandHeldItemLocks.isLocked(standEntity, InteractionHand.OFF_HAND);
		switch (action) {
			case DROP, DROP_FULL_STACK -> {
				boolean singleItem = action == Action.DROP;
				if (!mainLocked && !standEntity.getMainHandItem().isEmpty()) {
					standEntity.tossItem(InteractionHand.MAIN_HAND, singleItem);
				}
				else if (!offLocked && !standEntity.getOffhandItem().isEmpty()) {
					standEntity.tossItem(InteractionHand.OFF_HAND, singleItem);
				}
			}
			case SWAP_HANDS -> {
				if (mainLocked || offLocked) return;
				ItemStack lItem = standEntity.getOffhandItem();
				ItemStack rItem = standEntity.getMainHandItem();
				standEntity.setItemInHand(InteractionHand.OFF_HAND, rItem);
				standEntity.setItemInHand(InteractionHand.MAIN_HAND, lItem);
			}
			case SWAP_USER_AND_STAND -> {
				if (!standEntity.canHoldItems() || StandItemSwapEvent.post(user, standEntity)) {
					return;
				}
				if (mainLocked || offLocked) {
					ConditionCheck.sendActionFailedMessage(null, ConditionCheck.createNegative("stand_hand_locked"), user);
					return;
				}
				ConditionCheck condition = distanceCondition(standEntity, user);
				if (!condition.isPositive()) {
					ConditionCheck.sendActionFailedMessage(null, condition, user);
					return;
				}
				ItemStack lUserItem = user.getOffhandItem();
				ItemStack rUserItem = user.getMainHandItem();
				int lUserItemCount = lUserItem.getCount();
				int rUserItemCount = rUserItem.getCount();

				// if the player is holding any items, give them to the stand
				if (!lUserItem.isEmpty() || !rUserItem.isEmpty()) {
					standEntity.addItem(rUserItem);
					standEntity.addItem(lUserItem);
					boolean gaveSomethingToStand = lUserItem.getCount() < lUserItemCount || rUserItem.getCount() < rUserItemCount;
					if (!gaveSomethingToStand) {
						// swap the player's non-empty items with stand's
						if (!lUserItem.isEmpty()) swapItemsInHand(standEntity, user, InteractionHand.OFF_HAND);
						if (!rUserItem.isEmpty()) swapItemsInHand(standEntity, user, InteractionHand.MAIN_HAND);
					}
				}
				// or, if the player's hands are empty, *take* both items from the stand
				else {
					ItemStack rStandItem = standEntity.getMainHandItem();
					// the stand only has an item in offhand, put it to the player's main hand
					if (rStandItem.isEmpty()) {
						ItemStack lStandItem = standEntity.getOffhandItem();
						standEntity.setItemInHand(InteractionHand.OFF_HAND, rUserItem /* which is empty btw */);
						user.setItemInHand(InteractionHand.MAIN_HAND, lStandItem);
					}
					else {
						swapItemsInHand(standEntity, user, InteractionHand.MAIN_HAND);
						swapItemsInHand(standEntity, user, InteractionHand.OFF_HAND);
					}
				}
			}
		}
	}

	public static void swapItemsInHand(LivingEntity stand, LivingEntity user, InteractionHand hand) {
		ItemStack userItem = user.getItemInHand(hand);
		ItemStack standItem = stand.getItemInHand(hand);
		stand.setItemInHand(hand, userItem);
		user.setItemInHand(hand, standItem);
	}
	
	public static ConditionCheck distanceCondition(StandEntity stand, LivingEntity user) {
		if (stand == null || user == null) return ConditionCheck.NEGATIVE;
		
		if (!stand.isFollowingUser() && MathUtil.getAABBDistance(stand.getBoundingBox(), user.getBoundingBox()) > 4.5) {
			return ConditionCheck.createNegative("stand_user_too_far");
		}
		
		return ConditionCheck.POSITIVE;
	}
	
}
