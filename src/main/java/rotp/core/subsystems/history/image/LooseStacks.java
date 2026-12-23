package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.StandHands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * What a player holds although their saved data does not say so: on the cursor, in the 2 x 2 grid, in the inputs of a
 * menu of the game, and in the hands of their Stand. Closing the menu gives the first back, so it is theirs like all else
 * in the inventory. Without it a stack that somebody has just taken out of a chest, or handed to their Stand, would be
 * there twice after a rewind.
 */
public final class LooseStacks {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final String KEY = "jojo_ripples:loose_stacks";
	/** With the hand's ordinal in place of an inventory slot. */
	private static final String STANDS_HANDS = "jojo_ripples:stands_hands";
	private static final String GAMES_MENUS = "net.minecraft.";
	private static final String INVENTORY = "Inventory";
	private static final String SLOT = "Slot";

	private LooseStacks() {}

	/** Whether the menu is the game's own. Of another mod's nobody knows which slots only show what lies elsewhere. */
	public static boolean isOfTheGame(AbstractContainerMenu menu) {
		return menu.getClass().getName().startsWith(GAMES_MENUS);
	}

	/**
	 * Writes them into the player's saved data, or a part of it, beside what the game writes. {@link #intoInventory} takes
	 * them out again. Server thread.
	 */
	public static void write(ServerPlayer player, CompoundTag saved) {
		addLoose(player, inMenus(player), saved);
	}

	/**
	 * What {@link #write} and {@link #writeHeldByStand} would write, as it is now, with empty stacks among it: for whoever
	 * looks often whether it is another. Read only. Server thread.
	 */
	public static List<ItemStack> of(ServerPlayer player) {
		List<ItemStack> stacks = inMenus(player);
		StandPower power = StandPower.get(player);
		if (power != null) {
			stacks.addAll(StandHands.of(power.getSummonedStandEntity()).stacks());
			stacks.addAll(power.keptItems());
		}
		return stacks;
	}

	private static List<ItemStack> inMenus(ServerPlayer player) {
		AbstractContainerMenu own = player.inventoryMenu;
		AbstractContainerMenu open = player.containerMenu;
		List<ItemStack> stacks = new ArrayList<>(player.inventoryMenu.getCraftSlots().getItems());
		stacks.add(own.getCarried());
		if (open != own) {
			stacks.add(open.getCarried());
			if (isOfTheGame(open)) {
				open.slots.stream().filter(slot -> isInput(open, slot)).map(Slot::getItem).forEach(stacks::add);
			}
		}
		return stacks;
	}

	private static void addLoose(ServerPlayer player, List<ItemStack> stacks, CompoundTag saved) {
		ListTag loose = saved.getList(KEY, Tag.TAG_COMPOUND);
		for (ItemStack stack : stacks) {
			CompoundTag one = save(player, stack);
			if (one != null) {
				loose.add(one);
			}
		}
		if (!loose.isEmpty()) {
			saved.put(KEY, loose);
		}
	}

	@Nullable
	private static CompoundTag save(ServerPlayer player, ItemStack stack) {
		return stack.isEmpty() ? null : ForeignCode.get(() -> (CompoundTag) stack.save(player.registryAccess()),
				failure -> LogOnce.warn(LOGGER, stack.getItem(),
						"World history: a stack of {} on a cursor, in a menu or in a Stand's hand cannot be saved and is left out",
						stack.getItem(), failure));
	}

	/**
	 * Writes what the player's Stand holds, beside what {@link #write} does. {@link #takeHands} takes it out again, or
	 * {@link #loosenHands} if the Stand will not be out. What it held and the player did not get yet has left the hands
	 * already: that is a loose stack. Server thread.
	 */
	public static void writeHeldByStand(ServerPlayer player, CompoundTag saved) {
		StandPower power = StandPower.get(player);
		if (power == null) {
			return;
		}
		ListTag hands = new ListTag();
		StandHands.of(power.getSummonedStandEntity()).forEach((hand, stack) -> {
			CompoundTag one = save(player, stack);
			if (one != null) {
				one.putByte(SLOT, (byte) hand.ordinal());
				hands.add(one);
			}
		});
		if (!hands.isEmpty()) {
			saved.put(STANDS_HANDS, hands);
		}
		addLoose(player, power.keptItems(), saved);
	}

	/** Takes what the Stand held out of an image, for whoever gives it to the Stand again. */
	public static StandHands takeHands(CompoundTag image, HolderLookup.Provider registries) {
		Map<InteractionHand, ItemStack> held = new EnumMap<>(InteractionHand.class);
		for (Tag tag : image.getList(STANDS_HANDS, Tag.TAG_COMPOUND)) {
			CompoundTag one = (CompoundTag) tag;
			held.put(one.getByte(SLOT) == InteractionHand.MAIN_HAND.ordinal() ? InteractionHand.MAIN_HAND
					: InteractionHand.OFF_HAND, ItemStack.parseOptional(registries, one));
		}
		image.remove(STANDS_HANDS);
		return StandHands.holding(held);
	}

	/** Makes what the Stand held loose stacks, for whoever gets the image while their Stand is not out. */
	public static void loosenHands(CompoundTag image) {
		ListTag hands = image.getList(STANDS_HANDS, Tag.TAG_COMPOUND);
		image.remove(STANDS_HANDS);
		if (!hands.isEmpty()) {
			ListTag loose = image.getList(KEY, Tag.TAG_COMPOUND);
			loose.addAll(hands);
			image.put(KEY, loose);
		}
	}

	/** Whether closing the menu gives back what lies in the slot: a result is only shown, and a chest keeps its own. */
	private static boolean isInput(AbstractContainerMenu menu, Slot slot) {
		Container container = slot.container;
		if (container instanceof BlockEntity || container instanceof ResultContainer) {
			return false;
		}
		if (container instanceof MerchantContainer) {
			return slot.getContainerSlot() < 2;
		}
		return container instanceof CraftingContainer || container instanceof SimpleContainer && isWorkplace(menu)
				&& !(menu instanceof LoomMenu loom && slot == loom.getResultSlot());
	}

	/** Whether the menu's own slots are in no block: what lies in them is the player's, or a result. */
	private static boolean isWorkplace(AbstractContainerMenu menu) {
		return menu instanceof ItemCombinerMenu || menu instanceof GrindstoneMenu || menu instanceof EnchantmentMenu
				|| menu instanceof StonecutterMenu || menu instanceof CartographyTableMenu || menu instanceof BeaconMenu
				|| menu instanceof LoomMenu;
	}

	/**
	 * Whether what lies in a slot of an open menu is held by what was opened, a chest or a horse. In another mod's menu that
	 * is every slot but the player's own, also one that only shows a result.
	 */
	public static boolean isOfWhatWasOpened(AbstractContainerMenu menu, Slot slot) {
		Container container = slot.container;
		if (container instanceof BlockEntity) {
			return true;
		}
		boolean isPlayers = container instanceof Inventory || container instanceof PlayerEnderChestContainer
				|| isOfTheGame(menu) && (container instanceof CraftingContainer || isWorkplace(menu));
		return !isPlayers && !(container instanceof ResultContainer) && !(container instanceof MerchantContainer);
	}

	/**
	 * Puts the loose stacks of an image into free slots of its inventory: whoever gets the image has no menu open any more. An
	 * item proof against Stands is left out, also one in a box: it stays where it is now.
	 *
	 * @return those that found no free slot
	 */
	public static List<ItemStack> intoInventory(CompoundTag image, HolderLookup.Provider registries) {
		return intoInventory(image, registries, true);
	}

	/** @param proofItemsStay whether items proof against Stands stay where they are now; else they go in like all others */
	public static List<ItemStack> intoInventory(CompoundTag image, HolderLookup.Provider registries, boolean proofItemsStay) {
		ListTag loose = image.getList(KEY, Tag.TAG_COMPOUND);
		image.remove(KEY);
		List<ItemStack> over = new ArrayList<>();
		if (loose.isEmpty()) {
			return over;
		}
		ListTag inventory = image.getList(INVENTORY, Tag.TAG_COMPOUND);
		BitSet taken = new BitSet();
		inventory.forEach(tag -> taken.set(((CompoundTag) tag).getByte(SLOT) & 0xFF));
		for (Tag tag : loose) {
			ItemStack held = ItemStack.parseOptional(registries, (CompoundTag) tag);
			ItemStack stack = proofItemsStay ? StandProofHistory.withoutProof(held, registries) : held;
			if (stack.isEmpty()) {
				continue;
			}
			int slot = taken.nextClearBit(0);
			if (slot < Inventory.INVENTORY_SIZE) {
				CompoundTag saved = stack == held ? (CompoundTag) tag : (CompoundTag) stack.save(registries);
				taken.set(slot);
				saved.putByte(SLOT, (byte) slot);
				inventory.add(saved);
			}
			else {
				over.add(stack);
			}
		}
		image.put(INVENTORY, inventory);
		return over;
	}
}
