package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;

/** The block states of a file, each once, by number. {@link #NOTHING} stands for a cell the file says nothing about. */
final class StatePalette {
	static final int NOTHING = 0;

	private final Reference2IntOpenHashMap<BlockState> numbers = new Reference2IntOpenHashMap<>();
	private final List<BlockState> states = new ArrayList<>();

	int number(BlockState state) {
		int known = numbers.getInt(state);
		if (known == NOTHING) {
			states.add(state);
			known = states.size();
			numbers.put(state, known);
		}
		return known;
	}

	/** By number; the first is null. */
	BlockState[] states() {
		BlockState[] byNumber = new BlockState[states.size() + 1];
		for (int index = 0; index < states.size(); index++) {
			byNumber[index + 1] = states.get(index);
		}
		return byNumber;
	}

	ListTag save() {
		ListTag saved = new ListTag();
		for (BlockState state : states) {
			saved.add(NbtUtils.writeBlockState(state));
		}
		return saved;
	}

	/** By number; null for the first, and for a block whose mod is no longer there. */
	static BlockState[] load(ListTag saved, HolderGetter<Block> blocks) {
		BlockState[] states = new BlockState[saved.size() + 1];
		for (int index = 0; index < saved.size(); index++) {
			CompoundTag tag = saved.getCompound(index);
			// the game's own reader answers an unknown name with air
			states[index + 1] = isRegistered(tag, blocks) ? NbtUtils.readBlockState(blocks, tag) : null;
		}
		return states;
	}

	private static boolean isRegistered(CompoundTag tag, HolderGetter<Block> blocks) {
		@Nullable ResourceLocation name = tag.contains(StateHolder.NAME_TAG, Tag.TAG_STRING)
				? ResourceLocation.tryParse(tag.getString(StateHolder.NAME_TAG)) : null;
		return name != null && blocks.get(ResourceKey.create(Registries.BLOCK, name)).isPresent();
	}
}
