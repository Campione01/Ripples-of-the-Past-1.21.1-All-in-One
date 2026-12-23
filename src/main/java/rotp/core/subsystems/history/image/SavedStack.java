package rotp.core.subsystems.history.image;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/** An item as the game writes it into saved data; what it names {@code count} was {@code Count} before its version 1.20.5. */
public final class SavedStack {
	public static final String ID = "id";
	public static final String COMPONENTS = "components";
	private static final String COUNT = "count";
	private static final String OLD_COUNT = "Count";

	private SavedStack() {}

	/** An item with its count: what is in it is the item's business, not the holder's. */
	public static boolean is(CompoundTag tag) {
		return tag.contains(ID, Tag.TAG_STRING)
				&& (tag.contains(COUNT, Tag.TAG_ANY_NUMERIC) || tag.contains(OLD_COUNT, Tag.TAG_ANY_NUMERIC));
	}

	public static int count(CompoundTag stack) {
		return stack.getInt(countName(stack));
	}

	public static void setCount(CompoundTag stack, int count) {
		stack.putInt(countName(stack), count);
	}

	private static String countName(CompoundTag stack) {
		return stack.contains(COUNT) ? COUNT : OLD_COUNT;
	}

	/** One of the item, whatever its count: the game reads no stack that is larger than it allows. Empty if it is none. */
	public static ItemStack one(CompoundTag stack, HolderLookup.Provider registries) {
		CompoundTag one = stack.copy();
		one.putInt(COUNT, 1);
		return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), one).result()
				.orElse(ItemStack.EMPTY);
	}
}
