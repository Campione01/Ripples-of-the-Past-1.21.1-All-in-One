package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.mixin.history.LevelChunkTicksHistoryAccessor;
import rotp.core.subsystems.timestop.TimeStopScheduledTickHold;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickContainerAccess;

/**
 * What one chunk was about to do at one moment. Taken once a second of many chunks, so it changes nothing in them and
 * holds the game's own tick objects, which its queue shares, instead of copies.
 */
final class ChunkTicks {
	private static final ChunkTicks NONE = new ChunkTicks(Waiting.none(), Waiting.none(), List.of());

	/** @param left for each tick how much of its own place's time is left until it is due */
	private record Waiting<T>(List<ScheduledTick<T>> ticks, long[] left) {
		static <T> Waiting<T> none() {
			return new Waiting<>(List.of(), new long[0]);
		}
	}

	private final Waiting<Block> blocks;
	private final Waiting<Fluid> fluids;
	private final List<BlockEventData> events;

	private ChunkTicks(Waiting<Block> blocks, Waiting<Fluid> fluids, List<BlockEventData> events) {
		this.blocks = blocks;
		this.fluids = fluids;
		this.events = events;
	}

	/** @param events the block events queued in the whole level */
	static ChunkTicks read(LevelChunk chunk, long gameTime, Collection<BlockEventData> events) {
		Waiting<Block> blocks = read(chunk.getBlockTicks(), gameTime);
		Waiting<Fluid> fluids = read(chunk.getFluidTicks(), gameTime);
		List<BlockEventData> own = List.of();
		if (!events.isEmpty()) {
			ChunkPos pos = chunk.getPos();
			own = events.stream().filter(event -> new ChunkPos(event.pos()).equals(pos)).toList();
		}
		return blocks.ticks().isEmpty() && fluids.ticks().isEmpty() && own.isEmpty() ? NONE
				: new ChunkTicks(blocks, fluids, own);
	}

	@SuppressWarnings("unchecked")
	private static <T> Waiting<T> read(TickContainerAccess<T> container, long gameTime) {
		LevelChunkTicks<T> queue = (LevelChunkTicks<T>) container;
		if (queue.count() == 0) {
			return Waiting.none();
		}
		List<ScheduledTick<T>> ticks = new ArrayList<>(queue.count());
		// a chunk that does not tick yet has not begun to count these down
		@Nullable List<SavedTick<T>> packed = ((LevelChunkTicksHistoryAccessor<T>) queue).jojo_ripples$pendingTicks();
		if (packed != null) {
			for (SavedTick<T> tick : packed) {
				ticks.add(tick.unpack(gameTime, ticks.size() - packed.size()));
			}
		}
		TimeStopScheduledTickHold<T> clock = TimeStopScheduledTickHold.clock(queue);
		queue.getAll().forEach(ticks::add);
		long[] left = new long[ticks.size()];
		for (int index = 0; index < left.length; index++) {
			left[index] = (long) Math.ceil(clock.leftTicks(ticks.get(index), gameTime));
		}
		return new Waiting<>(ticks, left);
	}

	int count() {
		return blocks.ticks().size() + fluids.ticks().size() + events.size();
	}

	/** What the accepted cells of several chunks were about to do at one moment, as if read then. */
	static DueTicks together(Collection<ChunkTicks> chunks, Predicate<BlockPos> cells) {
		List<DueTicks.Queued<Block>> blocks = new ArrayList<>();
		List<DueTicks.Queued<Fluid>> fluids = new ArrayList<>();
		List<BlockEventData> events = new ArrayList<>();
		for (ChunkTicks chunk : chunks) {
			collect(chunk.blocks, cells, blocks);
			collect(chunk.fluids, cells, fluids);
			chunk.events.stream().filter(event -> cells.test(event.pos())).forEach(events::add);
		}
		return new DueTicks(DueTicks.ordered(blocks), DueTicks.ordered(fluids), List.copyOf(events));
	}

	private static <T> void collect(Waiting<T> waiting, Predicate<BlockPos> cells, List<DueTicks.Queued<T>> into) {
		for (int index = 0; index < waiting.left().length; index++) {
			ScheduledTick<T> tick = waiting.ticks().get(index);
			if (cells.test(tick.pos())) {
				into.add(new DueTicks.Queued<>(new DueTicks.Due<>(tick.type(), tick.pos(), waiting.left()[index],
						tick.priority()), tick.subTickOrder()));
			}
		}
	}
}
