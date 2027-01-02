package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.WorldCopies;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.ClackersEntity;
import rotp.core.mechanics.clothes.EntityClothesInventory;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.LooseStacks;
import rotp.core.subsystems.history.image.SavedStack;
import rotp.core.subsystems.history.image.StackForms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;

/** Who has which items at this moment. Server thread. */
final class HeldItems {
	/**
	 * Of the core's own data on a player only the clothes hold items, or what waits for their hands and is counted
	 * there.
	 */
	private static final String OF_THE_CORE = JojoMod.MOD_ID + ":";

	private HeldItems() {}

	/** Adds to an account, in which nothing stands at zero. */
	static void add(Map<ItemForm, Long> account, ItemForm form, long count) {
		if (count != 0L) {
			account.merge(form, count, (then, more) -> then + more == 0L ? null : Long.valueOf(then + more));
		}
	}

	static Map<ItemForm, Long> counted(ItemStack stack, HolderLookup.Provider registries) {
		Map<ItemForm, Long> counts = new HashMap<>();
		ItemForm.forEach(stack, registries, (form, count) -> add(counts, form, count));
		return counts;
	}

	/** The stacks themselves, with empty ones, so that each keeps its place. */
	static List<ItemStack> of(ServerPlayer player) {
		List<ItemStack> stacks = new ArrayList<>(96);
		addAll(player.getInventory(), stacks);
		addAll(player.getEnderChestInventory(), stacks);
		stacks.addAll(LooseStacks.of(player));
		return stacks;
	}

	private static void addAll(Container container, List<ItemStack> stacks) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			stacks.add(container.getItem(slot));
		}
	}

	/** What a player has in slots that are not the game's, without what no rewind ever touches. */
	static Map<ItemForm, Long> wornBy(ServerPlayer player) {
		HolderLookup.Provider registries = player.registryAccess();
		Map<ItemForm, Long> worn = new HashMap<>();
		EntityClothesInventory clothes = EntityClothesInventory.getExisting(player);
		for (int slot = 0; clothes != null && slot < clothes.getContainerSize(); slot++) {
			ItemForm.forEach(clothes.getItem(slot), registries, (form, count) -> add(worn, form, count));
		}
		CompoundTag others = AttachmentHistory.sample(player, registries,
				id -> id.startsWith(OF_THE_CORE) || HistoryPreservation.isPlayerAttachmentKept(id));
		if (others != null) {
			BlockCopies.eachStack(others, (stack, size) -> StackForms.forEach(stack, size, registries,
					(form, count) -> add(worn, form, count)));
		}
		return worn;
	}

	static List<ItemStack> of(ServerLevel level, BlockPos pos) {
		BlockCopy copy = WorldCopies.takeBlock(level, pos);
		return copy != null ? stacks(copy::forEachStack, level.registryAccess()) : List.of();
	}

	static List<ItemStack> of(Entity being) {
		EntityCopy copy = WorldCopies.takeEntity(being);
		return copy != null ? stacks(copy::forEachStack, being.registryAccess()) : List.of();
	}

	private static List<ItemStack> stacks(Consumer<ObjIntConsumer<CompoundTag>> copy,
			HolderLookup.Provider registries) {
		List<ItemStack> stacks = new ArrayList<>();
		copy.accept((saved, count) -> stacks.add(SavedStack.one(saved, registries).copyWithCount(count)));
		return stacks;
	}

	/** The stack of an entity that is nothing but an item; null for any other. */
	@Nullable
	static ItemStack itself(Entity entity) {
		if (entity instanceof ItemEntity item) {
			return item.getItem();
		}
		if (entity instanceof ClackersEntity clackers) return clackers.pickupStack();
		return entity instanceof AbstractArrow arrow && arrow.pickup == AbstractArrow.Pickup.ALLOWED
				? arrow.getPickupItemStackOrigin() : null;
	}

	static boolean hasEnded(Entity entity) {
		Entity.RemovalReason reason = entity.getRemovalReason();
		return reason != null && reason.shouldDestroy();
	}

	static List<ItemStack> copies(List<ItemStack> stacks) {
		List<ItemStack> copies = new ArrayList<>(stacks.size());
		stacks.forEach(stack -> copies.add(stack.copy()));
		return copies;
	}
}
