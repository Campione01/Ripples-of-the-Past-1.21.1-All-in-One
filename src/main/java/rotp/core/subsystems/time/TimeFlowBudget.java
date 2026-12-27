package rotp.core.subsystems.time;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

/**
 * One level's extra work. Keep the normal tick at its native call site. When that site runs out of work units,
 * reserve the next tick's units for unpaid clocks first, rotating served clocks to the back. Only a clock that
 * actually comes back can spend those units. A stopped clock keeps its balance without holding a place indefinitely.
 * Unpaid steps travel with the owner in its own saved data. Only the transient fair queue belongs to the level.
 */
@ApiStatus.Internal
public final class TimeFlowBudget<T extends IAttachmentHolder> {
	/** Only extra steps. Random steps count points of speed, not the number of sections they visit. */
	public record Phase(long tick, long executed, long owed, long totalExecuted) {}

	private final List<Clock<T>> active = new ArrayList<>();
	private final ArrayDeque<Clock<T>> waiting = new ArrayDeque<>();
	private final ArrayDeque<Clock<T>> round = new ArrayDeque<>();
	private final int limit;
	private final int batchLimit;
	private long tick = Long.MIN_VALUE;
	private int free;

	TimeFlowBudget(int limit, int batchLimit) {
		this.limit = limit;
		this.batchLimit = batchLimit;
	}

	void roll(long now) {
		for (Clock<T> clock : active) {
			if (clock.owed() > 0 && !clock.queued) {
				waiting.addLast(clock);
				clock.queued = true;
			}
		}
		active.clear();
		free = limit;
		for (int count = waiting.size(); count > 0; count--) {
			Clock<T> clock = waiting.removeFirst();
			if (clock.tick != tick || clock.owed() == 0 || clock != find(clock.get())) {
				clock.queued = false;
				continue;
			}
			waiting.addLast(clock);
			clock.reservedAt = now;
			clock.reserved = 0;
		}
		if (!waiting.isEmpty()) {
			Clock<T> last = reserveRounds(false, null);
			// Only after the old work has a place, give those clocks first refusal on their usual new work.
			if (free > 0 && round.isEmpty()) last = reserveRounds(true, last);
			round.clear();
			if (last != null) {
				while (waiting.getLast() != last) waiting.addLast(waiting.removeFirst());
			}
		}
		tick = now;
	}

	// One whole step per clock per round. Finishing a partial round at the same clock every tick would
	// concentrate a permanent shortfall there. Resume after the last clock that received a step.
	private Clock<T> reserveRounds(boolean includeNew, Clock<T> last) {
		round.addAll(waiting);
		while (!round.isEmpty()) {
			Clock<T> clock = round.getFirst();
			int steps = (int) Math.min(batchLimit, clock.owed() + (includeNew ? clock.wanted : 0));
			int booked = clock.reserved / clock.cost;
			if (booked < steps && free < clock.cost) break;
			round.removeFirst();
			if (booked >= steps) continue;
			clock.reserved += clock.cost;
			free -= clock.cost;
			last = clock;
			if (booked + 1 < steps) round.addLast(clock);
		}
		return last;
	}

	boolean owes(T owner, boolean motion) {
		Clock<T> clock = find(owner);
		return clock != null && clock.owed(motion) > 0;
	}

	/** Writes off the owner's unpaid steps above this many. For work nobody can count; call it before {@link #offer}. */
	void keepAtMost(T owner, long steps) {
		Clock<T> clock = find(owner);
		if (clock != null && clock.regular > steps) clock.regular = steps;
	}

	/** Request once per native visit. Do not count an offer as executed until the caller actually takes it. */
	int offer(T owner, int wanted, int cost, boolean motion) {
		Clock<T> clock = find(owner);
		if (wanted == 0 && (clock == null || clock.owed(motion) == 0)) return 0;
		if (clock == null) {
			clock = getOrCreate(owner);
		}
		// Dirty the owner on a shortfall and on repayment, without causing a neighbour update.
		if (clock.owed() > 0 || wanted * (long) cost > free + clock.reserved) dirty(owner);
		if (clock.tick != tick) {
			clock.tick = tick;
			clock.executed = 0;
			active.add(clock);
		}
		if (clock.reservedAt == tick) {
			free += clock.reserved;
			clock.reserved = 0;
		}
		clock.cost = cost;
		clock.wanted = wanted;
		if (motion) clock.motion += wanted;
		else clock.regular += wanted;
		return (int) Math.min(clock.owed(motion), Math.min(batchLimit, free / cost));
	}

	int take(T owner, int steps, boolean motion) {
		Clock<T> clock = find(owner);
		if (clock == null || clock.tick != tick) return 0;
		int taken = (int) Math.min(clock.owed(motion), Math.min(steps, free / clock.cost));
		free -= taken * clock.cost;
		if (motion) clock.motion -= taken;
		else clock.regular -= taken;
		clock.executed += taken;
		clock.totalExecuted += taken;
		return taken;
	}

	/** Compatibility for callers that take anonymous units directly. They cannot spend someone else's reservation. */
	int takeFree(int wanted) {
		int taken = Math.clamp(wanted, 0, free);
		free -= taken;
		return taken;
	}

	Phase phase(long now, T owner) {
		Clock<T> clock = find(owner);
		return clock == null ? new Phase(now, 0, 0, 0) : clock.phase(now);
	}

	void forEach(long now, BiConsumer<T, Phase> visitor) {
		if (tick != now) return;
		for (Clock<T> clock : active) {
			T owner = clock.get();
			if (owner != null) visitor.accept(owner, clock.phase(now));
		}
	}

	private static void dirty(IAttachmentHolder owner) {
		if (owner instanceof LevelChunk chunk) chunk.setUnsaved(true);
		if (owner instanceof BlockEntity machine && machine.getLevel() != null) {
			machine.getLevel().blockEntityChanged(machine.getBlockPos());
		}
	}

	@SuppressWarnings("unchecked")
	private Clock<T> find(T owner) {
		if (owner == null || !owner.hasAttachments()) return null;
		return (Clock<T>) owner.getExistingDataOrNull(ModDataAttachmentTypes.TIME_FLOW_CLOCK.get());
	}

	@SuppressWarnings("unchecked")
	private Clock<T> getOrCreate(T owner) {
		return (Clock<T>) owner.getData(ModDataAttachmentTypes.TIME_FLOW_CLOCK.get());
	}

	public static AttachmentType<Clock<?>> attachment() {
		return AttachmentType.<Clock<?>>builder(holder -> new Clock<>(holder))
				.serialize(new IAttachmentSerializer<CompoundTag, Clock<?>>() {
					@Override
					public Clock<?> read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
						var clock = new Clock<>(holder);
						clock.regular = tag.getLong("steps");
						clock.motion = tag.getLong("motion");
						clock.totalExecuted = tag.getLong("served");
						return clock;
					}

					@Override
					public CompoundTag write(Clock<?> clock, HolderLookup.Provider registries) {
						if (clock.owed() == 0) return null;
						CompoundTag tag = new CompoundTag();
						tag.putLong("steps", clock.regular);
						tag.putLong("motion", clock.motion);
						tag.putLong("served", clock.totalExecuted);
						return tag;
					}
				}).build();
	}

	public static final class Clock<T> extends WeakReference<T> {
		long tick = Long.MIN_VALUE;
		long reservedAt = Long.MIN_VALUE;
		long executed;
		long totalExecuted;
		long regular;
		long motion;
		int cost;
		int wanted;
		int reserved;
		boolean queued;

		Clock(T owner) {
			super(owner);
		}

		long owed() {
			return regular + motion;
		}

		long owed(boolean vehicleMotion) {
			return vehicleMotion ? motion : regular;
		}

		Phase phase(long now) {
			return new Phase(now, now == tick ? executed : 0, owed(), totalExecuted);
		}
	}
}
