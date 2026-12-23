package rotp.core.api.history;

import java.util.List;
import java.util.Objects;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.OutsideContents;
import rotp.core.subsystems.history.journal.HistoryChunk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * One block with everything in it, as it was when {@link WorldCopies#takeBlock} took it. Position, state and
 * {@link #data()} are all of it that can be stored; {@link #of} makes a copy of them again, which then lacks the object of
 * {@link CopyWay#OBJECT}. It does not change. Kept in memory it may hold on to its level: let go of it when the level closes.
 */
public final class BlockCopy {
	private final BlockPos pos;
	private final BlockState state;
	@Nullable private final CompoundTag data;
	@Nullable private final BlockEntity object;
	@Nullable private final LevelChunk chunk;

	private BlockCopy(BlockPos pos, BlockState state, @Nullable CompoundTag data, @Nullable BlockEntity object,
			@Nullable LevelChunk chunk) {
		this.pos = Objects.requireNonNull(pos, "pos").immutable();
		this.state = Objects.requireNonNull(state, "state");
		this.data = data;
		this.object = object;
		this.chunk = chunk;
	}

	/** @param data what {@link #data()} gave, which may have been stored since; null for a block without a block entity */
	public static BlockCopy of(BlockPos pos, BlockState state, @Nullable CompoundTag data) {
		return new BlockCopy(pos, state, data, null, null);
	}

	/** @param object the block entity itself where its data is not enough, else null */
	@ApiStatus.Internal
	public static BlockCopy of(LevelChunk chunk, BlockPos pos, BlockState state, @Nullable CompoundTag data,
			@Nullable BlockEntity object) {
		return new BlockCopy(pos, state, data, object, object != null ? chunk : null);
	}

	public BlockPos pos() {
		return pos;
	}

	public BlockState state() {
		return state;
	}

	/**
	 * What the game would save of the block entity, and beside it what was seen from outside if that is not enough. Null if
	 * there was none. Read only: copy it before a change.
	 */
	@Nullable
	public CompoundTag data() {
		return data;
	}

	/**
	 * Whether it says what the block held. It does not if the block entity can neither be saved nor looked into: such a
	 * block comes back as it is, and what went into it or out of it since then stays so.
	 */
	public boolean knowsContents() {
		return data == null || BlockCopies.knowsContents(data);
	}

	public CopyWay way() {
		return !BlockCopies.inParts(data) ? CopyWay.WHOLE : object() != null ? CopyWay.OBJECT : CopyWay.PARTS;
	}

	boolean isStill(BlockPos pos, BlockState state, @Nullable CompoundTag data, @Nullable BlockEntity object) {
		return this.state == state && this.pos.equals(pos) && object() == object && Objects.equals(this.data, data);
	}

	/** Whether the other copy says the same of the same place. */
	public boolean sameAs(BlockCopy other) {
		return state == other.state && pos.equals(other.pos) && Objects.equals(data, other.data);
	}

	/** Everything it holds, in stacks of any size; for {@link ProofItems#STAY} without what stays with others. */
	public List<ItemStack> items(HolderLookup.Provider registries, ProofItems proofItems) {
		return data != null ? BlockCopies.items(data, registries, proofItems == ProofItems.STAY) : List.of();
	}

	/**
	 * What it holds beyond another copy, whatever the slots. Of two copies of one block the later one says so what came into it
	 * in between, and the earlier one what went out of it.
	 */
	public List<ItemStack> itemsBeyond(BlockCopy other, HolderLookup.Provider registries, ProofItems proofItems) {
		return Objects.equals(data, other.data) ? List.of()
				: OutsideContents.beyond(items(registries, proofItems), other.items(registries, proofItems));
	}

	/**
	 * Names everything it holds without reading it, for whoever counts what went from one holder to another. What it only
	 * shows ({@link WorldCopies#nameShownItems}) is not held, nor what a vault shows or a spawner will make.
	 *
	 * @param visit gets the saved data of a stack, of which only id and components are to be used, and the number of items
	 */
	public void forEachStack(ObjIntConsumer<CompoundTag> visit) {
		if (data != null) {
			BlockCopies.forEachStack(data, visit);
		}
	}

	/** Null once its chunk has left memory: from there it comes back as another object. */
	@ApiStatus.Internal
	@Nullable
	public BlockEntity object() {
		return chunk != null && ((HistoryChunk) chunk).jojo_ripples$historyLoaded() ? object : null;
	}
}
