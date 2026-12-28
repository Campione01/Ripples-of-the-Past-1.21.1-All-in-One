package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

import rotp.core.mixin.timestop.ServerLevelBlockEventsInvoker;
import rotp.core.subsystems.timestop.TimeStopScheduledTickHold;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickContainerAccess;
import net.minecraft.world.ticks.TickPriority;

/**
 * What the cells of a place are about to do: scheduled block and fluid ticks with the time they have left, and queued
 * block events (a piston about to move). The lists are in the order in which the game would let them run when two are
 * due at once, across chunks.
 *
 * <p>Together with the block states of the same instant this is a machine in motion: put back together, it goes on
 * without being woken.</p>
 */
record DueTicks(List<Due<Block>> blocks, List<Due<Fluid>> fluids, List<BlockEventData> events) {
	static final DueTicks NONE = new DueTicks(List.of(), List.of(), List.of());

	/** @param leftTicks how many ticks of its own place's time are left until it is due, 0 or more */
	record Due<T>(T type, BlockPos pos, long leftTicks, TickPriority priority) {}

	record Queued<T>(Due<T> due, long order) {}

	/** Reads the cells of these chunks that the test accepts. */
	static DueTicks read(ServerLevel level, Collection<LevelChunk> chunks, Predicate<BlockPos> cells) {
		List<Queued<Block>> blocks = new ArrayList<>();
		List<Queued<Fluid>> fluids = new ArrayList<>();
		long now = level.getGameTime();
		for (LevelChunk chunk : chunks) {
			// a chunk that does not tick yet keeps its ticks packed; in the queue they wait just the same
			chunk.unpackTicks(now);
			read(queue(chunk.getBlockTicks()), now, cells, blocks);
			read(queue(chunk.getFluidTicks()), now, cells, fluids);
		}
		List<BlockEventData> events = new ArrayList<>();
		for (BlockEventData event : events(level)) {
			if (cells.test(event.pos())) {
				events.add(event);
			}
		}
		return new DueTicks(ordered(blocks), ordered(fluids), List.copyOf(events));
	}

	private static <T> void read(LevelChunkTicks<T> queue, long now, Predicate<BlockPos> cells, List<Queued<T>> into) {
		if (queue.peek() == null) {
			return;
		}
		TimeStopScheduledTickHold<T> clock = TimeStopScheduledTickHold.clock(queue);
		queue.getAll().forEach(tick -> {
			if (cells.test(tick.pos())) {
				long left = (long) Math.ceil(clock.leftTicks(tick, now));
				into.add(new Queued<>(new Due<>(tick.type(), tick.pos(), left, tick.priority()), tick.subTickOrder()));
			}
		});
	}

	static <T> List<Due<T>> ordered(List<Queued<T>> queued) {
		queued.sort(Comparator.comparingLong(Queued::order));
		return queued.stream().map(Queued::due).toList();
	}

	DueTicks only(Predicate<BlockPos> cells) {
		return new DueTicks(blocks.stream().filter(due -> cells.test(due.pos())).toList(),
				fluids.stream().filter(due -> cells.test(due.pos())).toList(),
				events.stream().filter(event -> cells.test(event.pos())).toList());
	}

	/** These and then the others, which have to be of other cells. */
	DueTicks and(DueTicks others) {
		return new DueTicks(all(blocks, others.blocks), all(fluids, others.fluids), all(events, others.events));
	}

	private static <E> List<E> all(List<E> some, List<E> others) {
		return Stream.concat(some.stream(), others.stream()).toList();
	}

	/** Takes every tick and event of the accepted cells out of these chunks. */
	static void clear(ServerLevel level, Collection<LevelChunk> chunks, Predicate<BlockPos> cells) {
		for (LevelChunk chunk : chunks) {
			// a tick taken out this way can leave its chunk noted as due too early; the game then finds nothing due and
			// corrects the note by itself
			queue(chunk.getBlockTicks()).removeIf(tick -> cells.test(tick.pos()));
			queue(chunk.getFluidTicks()).removeIf(tick -> cells.test(tick.pos()));
			chunk.setUnsaved(true);
		}
		events(level).removeIf(event -> cells.test(event.pos()));
	}

	/** Schedules all of it again, each with the time it had left. The cells must have been cleared before. */
	void schedule(ServerLevel level) {
		schedule(level, level.getBlockTicks(), blocks);
		schedule(level, level.getFluidTicks(), fluids);
		for (BlockEventData event : events) {
			level.blockEvent(event.pos(), event.block(), event.paramA(), event.paramB());
		}
	}

	private static <T> void schedule(ServerLevel level, LevelTickAccess<T> into, List<Due<T>> ticks) {
		long now = level.getGameTime();
		for (Due<T> due : ticks) {
			into.schedule(new ScheduledTick<>(due.type(), due.pos(), now + due.leftTicks(), due.priority(),
					level.nextSubTickCount()));
			if (!into.hasScheduledTick(due.pos(), due.type())) {
				throw new IllegalStateException("Could not schedule " + due);
			}
		}
	}

	static Collection<BlockEventData> events(ServerLevel level) {
		return ((ServerLevelBlockEventsInvoker) level).jojo_ripples$blockEvents();
	}

	@SuppressWarnings("unchecked")
	private static <T> LevelChunkTicks<T> queue(TickContainerAccess<T> ticks) {
		return (LevelChunkTicks<T>) ticks;
	}

	CompoundTag save() {
		CompoundTag saved = new CompoundTag();
		saved.put("blocks", save(blocks, BuiltInRegistries.BLOCK));
		saved.put("fluids", save(fluids, BuiltInRegistries.FLUID));
		ListTag savedEvents = new ListTag();
		for (BlockEventData event : events) {
			CompoundTag tag = new CompoundTag();
			tag.putString("type", BuiltInRegistries.BLOCK.getKey(event.block()).toString());
			tag.putLong("pos", event.pos().asLong());
			tag.putInt("a", event.paramA());
			tag.putInt("b", event.paramB());
			savedEvents.add(tag);
		}
		saved.put("events", savedEvents);
		return saved;
	}

	private static <T> ListTag save(List<Due<T>> ticks, Registry<T> types) {
		ListTag saved = new ListTag();
		for (Due<T> due : ticks) {
			CompoundTag tag = new CompoundTag();
			tag.putString("type", types.getKey(due.type()).toString());
			tag.putLong("pos", due.pos().asLong());
			tag.putLong("left", due.leftTicks());
			tag.putInt("priority", due.priority().getValue());
			saved.add(tag);
		}
		return saved;
	}

	/** What belongs to a mod that is no longer there is left out. */
	static DueTicks load(CompoundTag saved) {
		List<BlockEventData> events = new ArrayList<>();
		ListTag savedEvents = saved.getList("events", Tag.TAG_COMPOUND);
		for (int index = 0; index < savedEvents.size(); index++) {
			CompoundTag tag = savedEvents.getCompound(index);
			BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(tag.getString("type"))).ifPresent(block ->
					events.add(new BlockEventData(BlockPos.of(tag.getLong("pos")), block, tag.getInt("a"), tag.getInt("b"))));
		}
		return new DueTicks(load(saved.getList("blocks", Tag.TAG_COMPOUND), BuiltInRegistries.BLOCK),
				load(saved.getList("fluids", Tag.TAG_COMPOUND), BuiltInRegistries.FLUID), List.copyOf(events));
	}

	private static <T> List<Due<T>> load(ListTag saved, Registry<T> types) {
		List<Due<T>> ticks = new ArrayList<>(saved.size());
		for (int index = 0; index < saved.size(); index++) {
			CompoundTag tag = saved.getCompound(index);
			types.getOptional(ResourceLocation.tryParse(tag.getString("type"))).ifPresent(type -> ticks.add(new Due<>(type,
					BlockPos.of(tag.getLong("pos")), tag.getLong("left"), TickPriority.byValue(tag.getInt("priority")))));
		}
		return List.copyOf(ticks);
	}
}
