package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import rotp.core.subsystems.history.apply.Recovery;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * What players give up and what they are handed as a part of a write: out of their bag, into it, and at their feet what finds
 * no room there.
 */
final class AreaGifts {
	/** @param stack no larger than the game saves one */
	record Gift(UUID player, ItemStack stack) {}

	/**
	 * @param taken      what goes out of a bag before anything goes into one: that much of it, in this very form, is in there.
	 *                   Its stacks may be of any size
	 * @param stacks     what goes into a bag
	 * @param experience points, by the player who gets them: only for players who are put back in the same write
	 */
	record Handout(List<Gift> taken, List<Gift> stacks, Map<UUID, Integer> experience) {
		static final Handout NOTHING = new Handout(List.of(), List.of(), Map.of());
	}

	private final MinecraftServer server;
	private final Handout handout;
	private final Map<UUID, List<ItemStack>> bagsBefore = new LinkedHashMap<>();
	private final List<ItemEntity> atFeet = new ArrayList<>();

	AreaGifts(MinecraftServer server, Handout handout) {
		this.server = server;
		this.handout = handout;
	}

	/** Throws if something can be handed to nobody, or if somebody does not have what they are to give up. */
	void hand() {
		for (Gift price : handout.taken()) {
			takeOut(bagOf(player(price.player())), price.stack());
		}
		for (Gift gift : handout.stacks()) {
			ServerPlayer player = player(gift.player());
			ItemStack rest = gift.stack().copy();
			// the bag of somebody on the death screen is thrown away when they get up
			if (player.isAlive()) {
				putInto(bagOf(player), rest);
			}
			while (!rest.isEmpty()) {
				layDown(player, rest.split(rest.getMaxStackSize()));
			}
		}
		// taken back with the player, who gets their body of before the write again
		handout.experience().forEach((uuid, points) -> player(uuid).giveExperiencePoints(points));
	}

	/** The bag of somebody, about to be changed. */
	private Inventory bagOf(ServerPlayer player) {
		bagsBefore.computeIfAbsent(player.getUUID(), uuid -> copyOf(player.getInventory()));
		return player.getInventory();
	}

	/** What somebody wears is not in their bag. */
	private static IntStream slots() {
		return IntStream.concat(IntStream.range(0, Inventory.INVENTORY_SIZE), IntStream.of(Inventory.SLOT_OFFHAND));
	}

	/** How many of exactly this item are in a bag. */
	static int count(Inventory bag, ItemStack item) {
		return slots().mapToObj(bag::getItem).filter(stack -> ItemStack.isSameItemSameComponents(stack, item))
				.mapToInt(ItemStack::getCount).sum();
	}

	private static void takeOut(Inventory bag, ItemStack price) {
		int left = price.getCount();
		for (int slot : slots().toArray()) {
			ItemStack there = bag.getItem(slot);
			if (left > 0 && ItemStack.isSameItemSameComponents(there, price)) {
				int some = Math.min(left, there.getCount());
				bag.setItem(slot, some < there.getCount() ? there.copyWithCount(there.getCount() - some) : ItemStack.EMPTY);
				left -= some;
			}
		}
		if (left > 0) {
			throw new IllegalStateException(bag.player.getUUID() + " has " + left + " too few of " + price);
		}
	}

	/** Leaves in the stack what finds no room. The game's own way makes away with that in creative mode. */
	private static void putInto(Inventory bag, ItemStack rest) {
		while (!rest.isEmpty()) {
			int slot = bag.getSlotWithRemainingSpace(rest);
			if (slot < 0) {
				slot = bag.getFreeSlot();
			}
			if (slot < 0) {
				return;
			}
			int there = bag.getItem(slot).getCount();
			int more = Math.min(rest.getCount(), bag.getMaxStackSize(rest) - there);
			bag.setItem(slot, rest.copyWithCount(there + more));
			rest.shrink(more);
		}
	}

	private static List<ItemStack> copyOf(Inventory bag) {
		List<ItemStack> copy = new ArrayList<>(bag.getContainerSize());
		for (int slot = 0; slot < bag.getContainerSize(); slot++) {
			copy.add(bag.getItem(slot).copy());
		}
		return copy;
	}

	private void layDown(ServerPlayer player, ItemStack stack) {
		ItemEntity item = new ItemEntity(player.serverLevel(), player.getX(), player.getY(), player.getZ(), stack, 0.0, 0.0, 0.0);
		item.setDefaultPickUpDelay();
		atFeet.add(item);
		if (!player.serverLevel().addFreshEntity(item)) {
			throw new IllegalStateException("Could not lay " + stack + " at the feet of " + player.getUUID());
		}
	}

	private ServerPlayer player(UUID uuid) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player == null) {
			throw new IllegalStateException("No player online with the id " + uuid);
		}
		return player;
	}

	void undo() {
		Recovery recovery = new Recovery();
		for (ItemEntity item : atFeet) {
			recovery.attempt(item::discard);
		}
		atFeet.clear();
		bagsBefore.forEach((uuid, before) -> recovery.attempt(() -> {
			Inventory bag = player(uuid).getInventory();
			for (int slot = 0; slot < before.size(); slot++) {
				bag.setItem(slot, before.get(slot));
			}
		}));
		bagsBefore.clear();
		recovery.throwIfFailed();
	}
}
