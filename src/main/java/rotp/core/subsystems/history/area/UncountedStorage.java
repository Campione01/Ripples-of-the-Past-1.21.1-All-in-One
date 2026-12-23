package rotp.core.subsystems.history.area;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.image.SavedStack;
import rotp.core.subsystems.time.ForeignMotion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Storages of other mods that keep how much there is of an item as a number of their own, beside its name and in no stack:
 * the cells of a network, a drawer. Nobody else can tell what was put into one or taken out of it. So if that has changed
 * since a moment, such a block does not go back: what somebody has put in would be gone, and nobody would know.
 */
final class UncountedStorage {
	private UncountedStorage() {}

	/** Whether a block may be one. The game's own blocks and those of this mod and its add-ons count what they hold. */
	static boolean isPossible(BlockState state) {
		if (!state.hasBlockEntity()) {
			return false;
		}
		String mod = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
		return !mod.equals(ResourceLocation.DEFAULT_NAMESPACE) && !ForeignMotion.awareMod(mod);
	}

	/**
	 * @param then what the block held at the moment; null for nothing
	 * @param now  what it holds now
	 */
	static boolean hasChanged(ServerLevel level, LevelChunk chunk, BlockPos pos, @Nullable CompoundTag then,
			CompoundTag now) {
		BlockState state = chunk.getBlockState(pos);
		if (now.equals(then)) {
			return false;
		}
		if (!numbersOfItems(then).equals(numbersOfItems(now))) {
			return true;
		}
		try {
			return showsMore(level, chunk, pos, state, now);
		}
		catch (RuntimeException exception) {
			AreaCopies.reportOnce(state.getBlock(), "cannot be asked how much it holds and stays as it is", exception);
			return true;
		}
	}

	/** Everything that names an item and says a number beside it, and is no stack. */
	private static Map<CompoundTag, Integer> numbersOfItems(@Nullable CompoundTag saved) {
		Map<CompoundTag, Integer> numbers = new HashMap<>();
		if (saved != null) {
			forEachInside(saved, inside -> {
				if (!SavedStack.is(inside) && holds(inside, UncountedStorage::isItemName)
						&& holds(inside, UncountedStorage::isNumber)) {
					numbers.merge(inside, 1, Integer::sum);
				}
			});
		}
		return numbers;
	}

	/** Every compound in the data, but not the block's own: that names the block and its position. */
	private static void forEachInside(Tag tag, Consumer<CompoundTag> visit) {
		if (tag instanceof CompoundTag compound) {
			for (String key : compound.getAllKeys()) {
				Tag value = compound.get(key);
				if (value instanceof CompoundTag inside) {
					visit.accept(inside);
				}
				forEachInside(value, visit);
			}
		}
		else if (tag instanceof ListTag list) {
			for (Tag element : list) {
				if (element instanceof CompoundTag inside) {
					visit.accept(inside);
				}
				forEachInside(element, visit);
			}
		}
	}

	private static boolean holds(CompoundTag compound, Predicate<Tag> which) {
		return compound.getAllKeys().stream().anyMatch(key -> which.test(compound.get(key)));
	}

	private static boolean isItemName(Tag tag) {
		ResourceLocation name = tag instanceof StringTag && tag.getAsString().indexOf(ResourceLocation.NAMESPACE_SEPARATOR) > 0
				? ResourceLocation.tryParse(tag.getAsString()) : null;
		return name != null && BuiltInRegistries.ITEM.containsKey(name);
	}

	// a byte is a slot or a switch
	private static boolean isNumber(Tag tag) {
		return tag instanceof ShortTag || tag instanceof IntTag || tag instanceof LongTag;
	}

	/** Whether it shows more of an item than its data has in stacks, and the data has that very number beside the item. */
	private static boolean showsMore(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState state, CompoundTag now) {
		BlockEntity block = BlockCopies.at(chunk, pos);
		// whoever asks a container for its stacks makes it roll its loot
		if (block == null || block instanceof RandomizableContainer container && container.getLootTable() != null) {
			return false;
		}
		Map<Item, Long> uncounted = new HashMap<>();
		List<ItemStack> shown = shownBy(level, pos, state, block);
		shown.forEach(stack -> uncounted.merge(stack.getItem(), (long) stack.getCount(), Long::sum));
		BlockCopies.forEachStack(now, (stack, count) -> uncounted.computeIfPresent(
				BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(stack.getString(SavedStack.ID))), (item, left) -> left - count));
		return shown.stream().anyMatch(stack -> uncounted.get(stack.getItem()) > 0L && saysNumberOf(now, stack));
	}

	private static List<ItemStack> shownBy(ServerLevel level, BlockPos pos, BlockState state, BlockEntity block) {
		IntFunction<ItemStack> slotOf;
		int slots;
		if (block instanceof Container container) {
			slotOf = container::getItem;
			slots = container.getContainerSize();
		}
		else {
			IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, block, null);
			for (Direction side : Direction.values()) {
				if (items == null) {
					items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, block, side);
				}
			}
			if (items == null) {
				return List.of();
			}
			slotOf = items::getStackInSlot;
			slots = items.getSlots();
		}
		return IntStream.range(0, slots).mapToObj(slotOf).filter(stack -> !stack.isEmpty()).toList();
	}

	private static boolean saysNumberOf(CompoundTag saved, ItemStack shown) {
		String name = String.valueOf(BuiltInRegistries.ITEM.getKey(shown.getItem()));
		Predicate<Tag> isItem = tag -> tag instanceof StringTag && tag.getAsString().equals(name);
		Predicate<CompoundTag> saysIt = compound -> holds(compound, tag -> tag instanceof NumericTag number
				&& !(tag instanceof ByteTag) && number.getAsLong() == shown.getCount())
				&& holds(compound, tag -> isItem.test(tag) || tag instanceof CompoundTag stack && isItem.test(stack.get(SavedStack.ID)))
				// a stack that says it itself has been counted
				&& !(SavedStack.is(compound) && SavedStack.count(compound) == shown.getCount());
		boolean[] found = {saysIt.test(saved)};
		forEachInside(saved, inside -> found[0] |= saysIt.test(inside));
		return found[0];
	}
}
