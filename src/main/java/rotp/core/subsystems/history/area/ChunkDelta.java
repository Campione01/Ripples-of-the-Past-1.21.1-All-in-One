package rotp.core.subsystems.history.area;

import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import io.netty.buffer.Unpooled;

import rotp.core.subsystems.history.journal.ChunkPage;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The cells of one chunk that hold another block after a write than before it, from the bottom up. Positions are packed
 * as in {@link ChunkPage#pack} against the lowest build height given here.
 */
final class ChunkDelta {
	private static final int FIRST_CAPACITY = 64;

	final ChunkPos chunk;
	final int minBuildHeight;
	private int[] cells = new int[FIRST_CAPACITY];
	private BlockState[] before = new BlockState[FIRST_CAPACITY];
	private BlockState[] after = new BlockState[FIRST_CAPACITY];
	private int size;

	ChunkDelta(ChunkPos chunk, int minBuildHeight) {
		this.chunk = chunk;
		this.minBuildHeight = minBuildHeight;
	}

	/** Adds a cell above every cell added so far. */
	void add(int cell, BlockState was, BlockState becomes) {
		if (size > 0 && cells[size - 1] >= cell) {
			throw new IllegalArgumentException("Cell " + cell + " after " + cells[size - 1]);
		}
		append(cell, was, becomes);
	}

	private void append(int cell, BlockState was, BlockState becomes) {
		if (size == cells.length) {
			cells = Arrays.copyOf(cells, size * 2);
			before = Arrays.copyOf(before, size * 2);
			after = Arrays.copyOf(after, size * 2);
		}
		cells[size] = cell;
		before[size] = was;
		after[size++] = becomes;
	}

	int size() {
		return size;
	}

	int cell(int index) {
		return cells[index];
	}

	BlockPos pos(int index) {
		return ChunkPage.unpack(cells[index], chunk, minBuildHeight);
	}

	BlockState before(int index) {
		return before[index];
	}

	BlockState after(int index) {
		return after[index];
	}

	/** The index of a cell, or below zero if it does not change. */
	int indexOf(BlockPos pos) {
		return Arrays.binarySearch(cells, 0, size, ChunkPage.pack(pos, minBuildHeight));
	}

	ChunkDelta only(Predicate<BlockPos> wanted) {
		ChunkDelta some = new ChunkDelta(chunk, minBuildHeight);
		for (int index = 0; index < size; index++) {
			if (wanted.test(pos(index))) {
				some.append(cells[index], before[index], after[index]);
			}
		}
		return some;
	}

	/** Collects cells in any order. */
	static final class Collector {
		private final ChunkDelta cells;

		Collector(ChunkPos chunk, int minBuildHeight) {
			cells = new ChunkDelta(chunk, minBuildHeight);
		}

		void add(int cell, BlockState was, BlockState becomes) {
			cells.append(cell, was, becomes);
		}

		ChunkDelta sorted() {
			int[] order = IntStream.range(0, cells.size).boxed()
					.sorted(Comparator.comparingInt(index -> cells.cells[index])).mapToInt(Integer::intValue).toArray();
			ChunkDelta sorted = new ChunkDelta(cells.chunk, cells.minBuildHeight);
			for (int index : order) {
				sorted.add(cells.cells[index], cells.before[index], cells.after[index]);
			}
			return sorted;
		}
	}

	CompoundTag save(StatePalette palette) {
		FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer(size * 4));
		int last = 0;
		for (int index = 0; index < size; index++) {
			out.writeVarInt(cells[index] - last);
			out.writeVarInt(palette.number(before[index]));
			out.writeVarInt(palette.number(after[index]));
			last = cells[index];
		}
		byte[] bytes = new byte[out.readableBytes()];
		out.readBytes(bytes);
		CompoundTag saved = new CompoundTag();
		saved.putLong("chunk", chunk.toLong());
		saved.putInt("size", size);
		saved.putByteArray("cells", bytes);
		return saved;
	}

	/** Leaves out a cell with a block, before or after, that is no longer there. */
	static ChunkDelta load(CompoundTag saved, BlockState[] states, int minBuildHeight) {
		ChunkDelta delta = new ChunkDelta(new ChunkPos(saved.getLong("chunk")), minBuildHeight);
		FriendlyByteBuf in = new FriendlyByteBuf(Unpooled.wrappedBuffer(saved.getByteArray("cells")));
		int cell = 0;
		for (int left = saved.getInt("size"); left > 0; left--) {
			cell += in.readVarInt();
			BlockState was = states[in.readVarInt()];
			BlockState becomes = states[in.readVarInt()];
			if (was != null && becomes != null) {
				delta.add(cell, was, becomes);
			}
		}
		return delta;
	}
}
