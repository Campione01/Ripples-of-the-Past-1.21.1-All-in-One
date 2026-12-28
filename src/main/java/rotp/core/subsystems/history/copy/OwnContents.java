package rotp.core.subsystems.history.copy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.image.SavedStack;
import rotp.core.subsystems.history.image.ShownItems;
import rotp.core.subsystems.history.image.StackForms;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.RandomizableContainer;

/**
 * What a block holds by its own saved data, counted: items by their form, fluids, and the loot of a container that
 * nobody has opened yet. Neither the block nor what stands around it is asked, so this can be told while its chunk
 * leaves memory.
 */
public final class OwnContents {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** Beside the id of a fluid, as the mod loader writes it: how much there is, in millibuckets. */
	private static final String AMOUNT = "amount";

	private final HolderLookup.Provider registries;
	/** By an item's form, a fluid's data without its amount, a loot table, or the name of a number beside a stack. */
	private final Map<Object, Long> counts = new HashMap<>();

	private OwnContents(HolderLookup.Provider registries) {
		this.registries = registries;
	}

	/**
	 * Whether a block holds as much of everything as at an earlier look, in whatever places. A clock that went on is no
	 * difference. No if what was seen from outside is not in the block's own data, and if the two cannot be compared.
	 *
	 * @param then a copy of {@link BlockCopies}, null if there was no block entity; {@code now} as well
	 */
	public static boolean areTheSame(@Nullable CompoundTag then, @Nullable CompoundTag now,
			HolderLookup.Provider registries) {
		return Objects.equals(then, now) || Boolean.TRUE.equals(ForeignCode.get(() -> {
			Map<Object, Long> before = in(then, registries);
			return before.equals(in(now, registries)) && !(before.isEmpty() && BlockCopies.inParts(then)
					&& OutsideContents.showsStacks(then.getCompound(BlockCopies.PARTS)));
		}, failure -> {
			String id = (then != null ? then : now).getString("id");
			LogOnce.warn(LOGGER, id, "World history: what {} holds could not be compared, so it counts as changed", id,
					failure);
		}));
	}

	private static Map<Object, Long> in(@Nullable CompoundTag copy, HolderLookup.Provider registries) {
		OwnContents contents = new OwnContents(registries);
		if (copy != null) {
			contents.addHolder(copy, ShownItems.heldIn(copy).stream().filter(BlockCopies::isOwnContent).toList());
			if (copy.contains(RandomizableContainer.LOOT_TABLE_TAG)) {
				contents.counts.put(copy.get(RandomizableContainer.LOOT_TABLE_TAG), 1L);
			}
		}
		contents.counts.values().removeIf(count -> count == 0L);
		return contents.counts;
	}

	private void add(@Nullable Tag tag) {
		if (tag instanceof ListTag list) {
			list.forEach(this::add);
		}
		else if (tag instanceof CompoundTag compound) {
			if (SavedStack.is(compound)) {
				StackForms.forEach(compound, SavedStack.count(compound), registries,
						(form, count) -> counts.merge(form, count, Long::sum));
			}
			else if (isFluid(compound)) {
				CompoundTag fluid = compound.copy();
				fluid.remove(AMOUNT);
				counts.merge(fluid, compound.getLong(AMOUNT), Long::sum);
			}
			else {
				addHolder(compound, ShownItems.heldIn(compound));
			}
		}
	}

	private void addHolder(CompoundTag holder, List<String> names) {
		names.forEach(name -> add(holder.get(name)));
		// a drawer writes how many there are beside what they are
		if (names.stream().anyMatch(name -> holder.get(name) instanceof CompoundTag one
				&& (SavedStack.is(one) || isFluid(one)))) {
			for (String name : names) {
				if (holder.get(name) instanceof NumericTag number) {
					counts.merge(name, number.getAsLong(), Long::sum);
				}
			}
		}
	}

	private static boolean isFluid(CompoundTag tag) {
		return tag.contains(SavedStack.ID, Tag.TAG_STRING) && tag.contains(AMOUNT, Tag.TAG_ANY_NUMERIC);
	}
}
