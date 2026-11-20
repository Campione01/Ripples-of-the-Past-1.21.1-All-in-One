package rotp.core.api.stand;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Server-authoritative locks on a Stand's hand slots. A locked item stays in its hand and is discarded when
 * the Stand drops its equipment. The owner keeps the authoritative copy. Locks live on the Stand and are never saved.
 */
public final class StandHeldItemLocks {
	private StandHeldItemLocks() {}

	/** Server only. An owner may lock the same hand twice. */
	public static boolean lock(StandEntity stand, InteractionHand hand, ResourceLocation owner) {
		return stand.lockHeldItem(hand, owner);
	}

	/** Server only. Releases a lock held by this owner. */
	public static boolean unlock(StandEntity stand, InteractionHand hand, ResourceLocation owner) {
		return stand.unlockHeldItem(hand, owner);
	}

	/** Reads the synced lock flags on either side. */
	public static boolean isLocked(StandEntity stand, InteractionHand hand) {
		return stand.isHeldItemLocked(hand);
	}

	/** Returns the server-side owner, or null when unlocked or on the client. */
	@Nullable
	public static ResourceLocation owner(StandEntity stand, InteractionHand hand) {
		return stand.heldItemLockOwner(hand);
	}

	/** Server only. Writes the hand while it is locked by this owner. */
	public static boolean set(StandEntity stand, InteractionHand hand, ResourceLocation owner, ItemStack stack) {
		return stand.setLockedHeldItem(hand, owner, stack);
	}
}
