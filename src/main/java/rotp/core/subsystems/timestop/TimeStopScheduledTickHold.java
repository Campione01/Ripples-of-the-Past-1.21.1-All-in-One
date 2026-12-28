package rotp.core.subsystems.timestop;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.LevelTimeRates.Channel;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import net.minecraft.world.ticks.ScheduledTick;

/**
 * One local clock per chunk and tick kind. Vanilla still owns uniqueness, queue visibility and simulation order.
 * A deadline in the vanilla heap is only a projection. Never reconstruct a balance from a rounded projection.
 */
@ApiStatus.Internal
public final class TimeStopScheduledTickHold<T> {
	public interface Queue<T> {
		TimeStopScheduledTickHold<T> jojo_ripples$clock();
	}

	public interface Index {
		void jojo_ripples$ratesChanged(boolean coverageChanged);
	}

	private record Key(BlockPos pos, Object type) {}
	private record Balance(double delay, long at, float rate, long order) {
		double remaining(long now) {
			return Math.max(0, delay - (now - at) * (double) rate);
		}
	}

	private final LevelChunkTicks<T> ticks;
	private final Map<Key, Balance> balances = new HashMap<>();
	private boolean projecting;
	private LevelChunk chunk;
	private ServerLevel level;
	private Channel channel;
	private float speed = 1;
	private boolean stopped;

	public TimeStopScheduledTickHold(LevelChunkTicks<T> ticks) {
		this.ticks = ticks;
	}

	@SuppressWarnings("unchecked")
	public static <T> TimeStopScheduledTickHold<T> clock(LevelChunkTicks<T> ticks) {
		return ((Queue<T>) ticks).jojo_ripples$clock();
	}

	public static void ratesChanged(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			refresh(level, true);
		}
	}

	static void refreshAt(ServerLevel level, BlockPos pos, boolean fluid) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk != null) {
			clock((LevelChunkTicks<?>) (fluid ? chunk.getFluidTicks() : chunk.getBlockTicks())).refresh(false);
		}
	}

	static void refresh(ServerLevel level, boolean coverageChanged) {
		((Index) level.getBlockTicks()).jojo_ripples$ratesChanged(coverageChanged);
		((Index) level.getFluidTicks()).jojo_ripples$ratesChanged(coverageChanged);
	}

	public void bind(ServerLevel level, LevelChunk chunk, Channel channel) {
		this.level = level;
		this.chunk = chunk;
		this.channel = channel;
		refresh(false);
	}

	public void refresh(boolean unpack) {
		if (level == null) return;
		ChunkPos pos = chunk.getPos();
		boolean freeze = level.hasData(ModDataAttachmentTypes.TIME_STOP.get())
				&& level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(pos);
		float rate = Math.min(EntityTimeRates.MAX_RATE, LevelTimeRates.rateAt(channel, level, pos.x, pos.z));
		if (!unpack && freeze == stopped && rate == speed) return;
		stopped = freeze;
		speed = rate;
		if (ticks.peek() == null || !freeze && rate == 1 && balances.isEmpty()) return;

		long now = level.getGameTime();
		var queued = ticks.getAll().toList();
		projecting = true;
		ticks.removeIf(tick -> true);
		projecting = false;
		for (ScheduledTick<T> tick : queued) {
			Key key = new Key(tick.pos(), tick.type());
			Balance previous = balances.get(key);
			double left = previous == null ? Math.max(0, tick.triggerTick() - now) : previous.remaining(now);
			long order = previous == null ? tick.subTickOrder() : previous.order();
			ticks.schedule(project(tick, key, left, now, order));
		}
		chunk.setUnsaved(true);
	}

	/** Ticks of its place's own time left until this queued tick is due; the queue itself shows only a projection. */
	public double leftTicks(ScheduledTick<T> tick, long now) {
		Balance balance = balances.get(new Key(tick.pos(), tick.type()));
		return balance == null ? Math.max(0, tick.triggerTick() - now) : balance.remaining(now);
	}

	public ScheduledTick<T> schedule(ScheduledTick<T> tick) {
		if (level == null || ticks.hasScheduledTick(tick.pos(), tick.type())) return tick;
		// Empty queues do not participate in the index walk when a field changes.
		if (ticks.peek() == null) refresh(false);
		Key key = new Key(tick.pos(), tick.type());
		balances.remove(key);
		if (!stopped && speed == 1) return tick;
		long now = level.getGameTime();
		chunk.setUnsaved(true);
		return project(tick, key, Math.max(0, tick.triggerTick() - now), now, tick.subTickOrder());
	}

	private ScheduledTick<T> project(ScheduledTick<T> tick, Key key, double left, long now, long order) {
		float rate = stopped && !(tick.type() instanceof CommandBlock) ? 0 : speed;
		balances.put(key, new Balance(left, now, rate, order));
		long due = rate == 0 ? Long.MAX_VALUE : now + (long) Math.ceil(left / rate);
		return new ScheduledTick<>(tick.type(), tick.pos(), due, tick.priority(), order);
	}

	/** A vanilla area clear cancels the associated delay as well. */
	@SuppressWarnings("unchecked")
	public void prune() {
		if (!projecting && !balances.isEmpty()
				&& balances.keySet().removeIf(key -> !ticks.hasScheduledTick(key.pos(), (T) key.type()))
				&& chunk != null) {
			chunk.setUnsaved(true);
		}
	}

	public void removed(ScheduledTick<T> tick) {
		if (!balances.isEmpty() && balances.remove(new Key(tick.pos(), tick.type())) != null && chunk != null) {
			chunk.setUnsaved(true);
		}
	}

	/** Extend the same vanilla NBT rows. Vanilla's integer delay remains usable even without this mod. */
	public void save(ListTag rows, long now, Function<T, String> name) {
		if (balances.isEmpty()) return;
		Map<Key, Balance> named = new HashMap<>();
		for (var entry : balances.entrySet()) {
			Key key = entry.getKey();
			@SuppressWarnings("unchecked") T type = (T) key.type();
			named.put(new Key(key.pos(), name.apply(type)), entry.getValue());
		}
		for (int i = 0; i < rows.size(); i++) {
			CompoundTag row = rows.getCompound(i);
			BlockPos pos = new BlockPos(row.getInt("x"), row.getInt("y"), row.getInt("z"));
			Balance balance = named.get(new Key(pos, row.getString("i")));
			if (balance != null) {
				double left = balance.remaining(now);
				row.putInt("t", (int) Math.ceil(left));
				row.putDouble("rotp_delay", left);
				row.putLong("rotp_order", balance.order());
			}
		}
	}

	/** The interval between saving and unpacking belongs to no active simulation. */
	public void load(ListTag rows, Function<String, Optional<T>> parser) {
		for (int i = 0; i < rows.size(); i++) {
			CompoundTag row = rows.getCompound(i);
			if (row.contains("rotp_delay")) {
				SavedTick.loadTick(row, parser).ifPresent(saved -> balances.put(new Key(saved.pos(), saved.type()),
						new Balance(row.getDouble("rotp_delay"), 0, 0, row.getLong("rotp_order"))));
			}
		}
	}
}
