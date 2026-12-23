package rotp.core.api.healing;

import rotp.core.api.stand.StandProofItems;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * What Crazy Diamond gives back to an add-on's item in a way of its own, step by step: a blade that broke, rust. It is asked
 * before the core's own repair, which fills up durability and strips enchantments, so it also answers for an item that is
 * otherwise safe from Stands ({@link StandProofItems}).
 */
public interface CrazyDiamondItemRestoration {
	/**
	 * Whether there is something on this stack to undo. On both sides, for every tick of a hold and for every warning drawn;
	 * must change nothing. While it says yes, the core's own repair leaves the stack alone.
	 */
	boolean canRestore(ItemStack stack);

	/**
	 * Undoes one step on a stack that {@link #canRestore} has just said yes to. Server side only, in the rhythm in which the core
	 * turns a cracked block into a whole one: every ten ticks at Crazy Diamond's full speed.
	 *
	 * @param user who has the stack in their off hand
	 * @return how much this step has undone, in points of durability, which is what the skill's training counts; 0 for nothing
	 */
	int restoreStep(LivingEntity user, StandEntity crazyDiamond, ItemStack stack);
}
