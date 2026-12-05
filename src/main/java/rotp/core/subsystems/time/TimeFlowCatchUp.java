package rotp.core.subsystems.time;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import rotp.core.core.JojoMod;

/**
 * A server that stalled runs the ticks it missed back to back (MinecraftServer#runServer), all of them unless it is over
 * two seconds behind and gave none up in the fifteen seconds before: then it gives them up, and its clients are set back
 * as for any entity. Its clients went on meanwhile. What they move by their own ticks at a field's rate they have moved
 * on by the very steps the server is now catching up with, and their step index has counted on with them. What the
 * server would send in those ticks is behind them: such an entity's place, drawn as a pull back for a frame or two, and
 * the level's time, which would set their step index back and have them take steps twice. So while it catches up the
 * server holds both back, and sends them as soon as it is on time again: a place that differs from the client's still
 * reaches it then. Server thread only.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class TimeFlowCatchUp {
	private static final Map<MinecraftServer, Clock> CLOCKS = new WeakHashMap<>();

	private TimeFlowCatchUp() {}

	/** Which of a server's ticks are ones it catches up with after a stall. Plain arithmetic: it loads no game class. */
	public static final class Clock {
		/** A tick that begins this many ticks or more after the one before it follows a stall. */
		public static final int STALL_TICKS = 3;
		/**
		 * The most ticks one catch-up holds back for, per tick its stall missed. A server still half a tick late after
		 * running twice the ticks it missed takes half a tick or more for each: it is overloaded, not catching up, and
		 * what it sends is behind its clients however long it holds.
		 */
		public static final int HOLD_PER_MISSED_TICK = 2;
		/** The most ticks one catch-up holds back for after a stall that missed half as many or fewer. */
		public static final int SHORT_STALL_HOLD = 40;

		private boolean begun;
		private long lastStart;
		private boolean holding;
		private long held;
		private long longestHold;
		private final Set<Object> timeHeld = new LinkedHashSet<>();

		/**
		 * A tick begins at {@code now} that was due at {@code due}; a tick lasts {@code perTick}, 0 while the server
		 * sprints. True if it is one the server catches up with: it began two ticks late or more, {@link #STALL_TICKS}
		 * or more after the tick before; or it follows such a tick and still began half a tick late or more, for
		 * {@link #HOLD_PER_MISSED_TICK} times the ticks the stall missed at most, and {@link #SHORT_STALL_HOLD} at least.
		 */
		public boolean begin(long now, long due, long perTick) {
			long gap = begun ? now - lastStart : 0L;
			begun = true;
			lastStart = now;
			if (perTick <= 0L) {
				holding = false;
				return false;
			}
			long late = now - due;
			if (holding) {
				holding = 2L * late >= perTick && ++held < longestHold;
			}
			else if (gap >= STALL_TICKS * perTick && late >= 2L * perTick) {
				holding = true;
				held = 0L;
				longestHold = Math.max(SHORT_STALL_HOLD, HOLD_PER_MISSED_TICK * (late / perTick));
			}
			return holding;
		}

		public boolean holding() {
			return holding;
		}

		/** The periodic time of this level was held back in this tick. */
		public void heldTime(Object level) {
			timeHeld.add(level);
		}

		/**
		 * The levels whose periodic time a catch-up held back, once, in the first tick after it: their time is to be
		 * sent now. None while it goes on.
		 */
		public List<Object> takeHeldTimes() {
			if (holding || timeHeld.isEmpty()) {
				return List.of();
			}
			List<Object> levels = List.copyOf(timeHeld);
			timeHeld.clear();
			return levels;
		}
	}

	@SubscribeEvent
	public static void serverTick(ServerTickEvent.Pre event) {
		MinecraftServer server = event.getServer();
		ServerTickRateManager rates = server.tickRateManager();
		long perTick = rates.nanosecondsPerTick();
		Clock clock = CLOCKS.computeIfAbsent(server, key -> new Clock());
		// MinecraftServer#runServer moves the next tick's time on before it runs this one.
		clock.begin(Util.getNanos(), server.getNextTickTime() - perTick, rates.isSprinting() ? 0L : perTick);
		for (Object key : clock.takeHeldTimes()) {
			ServerLevel level = key instanceof ResourceKey<?> dimension ? server.getLevel(dimension.cast(Registries.DIMENSION)
					.orElse(null)) : null;
			if (level != null) {
				((TimeSync) server).jojo_ripples$synchronizeTime(level);
			}
		}
	}

	@SubscribeEvent
	public static void serverStopped(ServerStoppedEvent event) {
		CLOCKS.remove(event.getServer());
	}

	/** Implemented by MinecraftServer: the time it sends a level's players every second. */
	public interface TimeSync {
		void jojo_ripples$synchronizeTime(ServerLevel level);
	}

	/** MinecraftServer#tickChildren, before the time it sends a level's players every second: false holds it back. */
	public static boolean sendsPeriodicTime(MinecraftServer server, ServerLevel level) {
		return sendsPeriodicTime(CLOCKS.get(server), level);
	}

	/** {@link #sendsPeriodicTime(MinecraftServer, ServerLevel)} by the server's clock, null for none yet. */
	public static boolean sendsPeriodicTime(@Nullable Clock clock, ServerLevel level) {
		return sendsPeriodicTime(clock, level.dimension(), TimeFlowEntitySync.anyToldIn(level));
	}

	/**
	 * Whether the periodic time of a level goes out, {@code told} if the clients in it were told a rate for an entity
	 * of it. In a level with none no client counts a step index, and its time goes as ever.
	 */
	public static boolean sendsPeriodicTime(@Nullable Clock clock, Object level, boolean told) {
		if (clock == null || !clock.holding() || !told) {
			return true;
		}
		clock.heldTime(level);
		return false;
	}

	/** ServerEntity#sendChanges: true if the tracker holds back all it would send of this entity in this tick. */
	public static boolean holdsPlace(Entity entity) {
		if (!TimeFlowEntitySync.anyTold()) {
			return false;
		}
		MinecraftServer server = entity.getServer();
		return holdsPlace(entity, server == null ? null : CLOCKS.get(server));
	}

	/**
	 * {@link #holdsPlace(Entity)} by the server's clock, null for none yet. Only what its clients move by their own
	 * ticks at a rate they were told: the place of one they follow is never ahead of the server, nor is one at rate 1
	 * paced by their step index.
	 */
	public static boolean holdsPlace(Entity entity, @Nullable Clock clock) {
		return clock != null && clock.holding() && TimeFlowEntitySync.simulatedByClients(entity)
				&& Float.isFinite(TimeFlowEntitySync.toldRate(entity));
	}
}
