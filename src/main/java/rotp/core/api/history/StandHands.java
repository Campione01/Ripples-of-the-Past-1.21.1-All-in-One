package rotp.core.api.history;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.image.StandProofHistory;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * What a Stand holds for its user, recorded and given back: for an ability that puts a user's bag back. The user may have
 * handed something to the Stand since then or taken it from there, and it would be there twice or not at all. A hand that
 * an ability keeps shut shows something of that ability's own, so it counts as no hand, and a Stand that cannot hold
 * things ({@link StandEntity#canHoldItems}) has none. Server thread only.
 */
public final class StandHands {
	/** Both hands empty. */
	public static final StandHands EMPTY = new StandHands(new TreeMap<>());

	/** By the ordinal of the hand; no empty stack. */
	private final SortedMap<Integer, ItemStack> held;

	private StandHands(SortedMap<Integer, ItemStack> held) {
		this.held = held;
	}

	/** @param stand null for a user who has none out: there is nothing in no hand */
	public static StandHands of(@Nullable StandEntity stand) {
		SortedMap<Integer, ItemStack> held = new TreeMap<>();
		for (InteractionHand hand : freeHands(stand)) {
			ItemStack stack = stand.getItemInHand(hand);
			if (!stack.isEmpty()) {
				held.put(hand.ordinal(), stack.copy());
			}
		}
		return new StandHands(held);
	}

	/** @param stacks by the hand they are in; an empty one is nothing. Copies are kept */
	public static StandHands holding(Map<InteractionHand, ItemStack> stacks) {
		SortedMap<Integer, ItemStack> held = new TreeMap<>();
		stacks.forEach((hand, stack) -> {
			if (!stack.isEmpty()) {
				held.put(hand.ordinal(), stack.copy());
			}
		});
		return new StandHands(held);
	}

	public boolean isEmpty() {
		return held.isEmpty();
	}

	/** Copies of what is held. */
	public List<ItemStack> stacks() {
		return held.values().stream().map(ItemStack::copy).toList();
	}

	/** Visits a copy of what each hand holds; no empty one. */
	public void forEach(BiConsumer<InteractionHand, ItemStack> visit) {
		held.forEach((hand, stack) -> visit.accept(InteractionHand.values()[hand], stack.copy()));
	}

	/**
	 * Makes a Stand hold this and nothing else.
	 *
	 * @param stand      the one that the user has out now, which may be another than it was then; null for none
	 * @param proofItems with {@link ProofItems#STAY} an item proof against Stands stays in the hand where it is now, and
	 *                   none comes back
	 * @return the stacks that find no hand now; the caller gives them to the user once nothing takes the step back
	 */
	public List<ItemStack> giveTo(@Nullable StandEntity stand, HolderLookup.Provider registries, ProofItems proofItems) {
		boolean proofItemsStay = proofItems == ProofItems.STAY;
		List<InteractionHand> free = freeHands(stand);
		SortedMap<Integer, ItemStack> hands = new TreeMap<>();
		List<ItemStack> over = new ArrayList<>();
		held.forEach((hand, stack) -> {
			if (free.contains(InteractionHand.values()[hand])) {
				hands.put(hand, stack.copy());
				return;
			}
			ItemStack left = proofItemsStay ? StandProofHistory.withoutProof(stack, registries) : stack;
			if (!left.isEmpty()) {
				over.add(left.copy());
			}
		});
		if (proofItemsStay) {
			StandProofHistory.turnBack(hands, of(stand).held, free.stream().mapToInt(InteractionHand::ordinal), registries,
					over);
		}
		for (InteractionHand hand : free) {
			stand.setItemInHand(hand, hands.getOrDefault(hand.ordinal(), ItemStack.EMPTY));
		}
		return over;
	}

	private static List<InteractionHand> freeHands(@Nullable StandEntity stand) {
		List<InteractionHand> free = new ArrayList<>();
		if (stand != null && stand.canHoldItems()) {
			for (InteractionHand hand : InteractionHand.values()) {
				if (!stand.isHeldItemLocked(hand)) {
					free.add(hand);
				}
			}
		}
		return free;
	}
}
