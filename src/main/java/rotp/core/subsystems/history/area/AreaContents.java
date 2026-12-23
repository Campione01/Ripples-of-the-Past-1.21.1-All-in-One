package rotp.core.subsystems.history.area;

import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Whether a block holds something somebody could miss: stacks, fluids, bees, the experience of a furnace, or loot nobody
 * has looked at yet. Asked of the block's own container, of what it shows to pipes, and of its saved data, so that a
 * container this mod does not know counts as well.
 */
final class AreaContents {
	private static final String ID_TAG = "id";
	/** The names under which the game, its older versions and other mods save how much there is of a stack or a fluid. */
	private static final List<String> AMOUNT_TAGS = List.of("count", "Count", "amount");
	/** In the saved data of a hive, those inside; the game keeps the name to itself. */
	private static final String BEES_TAG = "bees";
	/** In the saved data of a furnace, what it has smelted since somebody last took the experience for it. */
	private static final String SMELTED_TAG = "RecipesUsed";

	private AreaContents() {}

	/** Half a double chest counts as filled if the other half is. */
	static boolean isFilled(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState state) {
		if (isFilledAlone(level, chunk, pos, state)) {
			return true;
		}
		if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
			return false;
		}
		BlockPos beside = pos.relative(ChestBlock.getConnectedDirection(state));
		LevelChunk besideChunk = level.getChunkSource().getChunkNow(beside.getX() >> 4, beside.getZ() >> 4);
		if (besideChunk == null) {
			return false;
		}
		BlockState other = besideChunk.getBlockState(beside);
		return other.is(state.getBlock()) && other.getValue(ChestBlock.TYPE) == state.getValue(ChestBlock.TYPE).getOpposite()
				&& isFilledAlone(level, besideChunk, beside, other);
	}

	private static boolean isFilledAlone(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState state) {
		try {
			return holdsSomething(level, chunk, pos, state);
		}
		catch (RuntimeException exception) {
			// whoever cannot say what they hold may hold something
			AreaCopies.reportOnce(state.getBlock(), "cannot be asked what it holds and stays as it is", exception);
			return true;
		}
	}

	private static boolean holdsSomething(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState state) {
		BlockEntity block = chunk.getBlockEntity(pos);
		if (block == null) {
			return false;
		}
		// first of all: whoever asks such a container for its stacks makes it roll its loot
		if (block instanceof RandomizableContainer container && container.getLootTable() != null) {
			return true;
		}
		CompoundTag saved = AreaCopies.take(chunk, pos);
		// what its mod fails to save could not be given back
		if (saved == null || AreaCopies.isIncomplete(saved) || isFilled(saved)
				|| block instanceof Container container && !container.isEmpty()) {
			return true;
		}
		if (showsContents(level, pos, state, block, null)) {
			return true;
		}
		return Arrays.stream(Direction.values()).anyMatch(side -> showsContents(level, pos, state, block, side));
	}

	private static boolean showsContents(ServerLevel level, BlockPos pos, BlockState state, BlockEntity block,
			@Nullable Direction side) {
		IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, block, side);
		if (items != null) {
			for (int slot = 0; slot < items.getSlots(); slot++) {
				if (!items.getStackInSlot(slot).isEmpty()) {
					return true;
				}
			}
		}
		IFluidHandler fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, state, block, side);
		if (fluids != null) {
			for (int tank = 0; tank < fluids.getTanks(); tank++) {
				if (!fluids.getFluidInTank(tank).isEmpty()) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether saved data names an unrolled loot table, bees, smelting that has still to be paid out or, however deep, a
	 * stack of items or a fluid with its amount.
	 */
	static boolean isFilled(CompoundTag saved) {
		return saved.contains(RandomizableContainer.LOOT_TABLE_TAG, Tag.TAG_STRING)
				|| !saved.getList(BEES_TAG, Tag.TAG_COMPOUND).isEmpty() || !saved.getCompound(SMELTED_TAG).isEmpty()
				|| holdsStack(saved);
	}

	private static boolean holdsStack(Tag tag) {
		if (tag instanceof CompoundTag compound) {
			if (compound.contains(ID_TAG, Tag.TAG_STRING)
					&& AMOUNT_TAGS.stream().anyMatch(amount -> compound.getLong(amount) > 0L)) {
				return true;
			}
			for (String key : compound.getAllKeys()) {
				if (holdsStack(compound.get(key))) {
					return true;
				}
			}
		}
		else if (tag instanceof ListTag list) {
			for (Tag element : list) {
				if (holdsStack(element)) {
					return true;
				}
			}
		}
		return false;
	}
}
