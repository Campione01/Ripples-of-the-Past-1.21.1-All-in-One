package rotp.core.subsystems.time;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.time.TimeFields;
import rotp.core.api.time.TimeFields.Phase;
import rotp.core.api.time.TimeFields.Visual;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFieldsPacket;
import rotp.core.network.s2c.TrTimePhasesPacket;
import rotp.core.network.s2c.TrTimePhasesPacket.Entry;

/** Server thread. Geometry is per viewer, extra steps go only to the entity's actual trackers and itself. */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class TimeFieldSync {
	private static final Map<ServerPlayer, View> VIEWS = new WeakHashMap<>();
	private static long nextSession;

	private TimeFieldSync() {}

	@SubscribeEvent
	public static void join(PlayerEvent.PlayerLoggedInEvent event) {
		baseline(event.getEntity());
	}

	@SubscribeEvent
	public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		baseline(event.getEntity());
	}

	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
		baseline(event.getEntity());
	}

	private static void baseline(Entity viewer) {
		if (viewer instanceof ServerPlayer player && player.connection != null) {
			VIEWS.remove(player);
			view(player).refresh(player, true);
		}
	}

	private static View view(ServerPlayer player) {
		View view = VIEWS.get(player);
		if (view == null || !view.dimension.equals(player.level().dimension())) {
			view = new View(player.level().dimension());
			VIEWS.put(player, view);
		}
		return view;
	}

	@SubscribeEvent
	public static void tracking(PlayerEvent.StartTracking event) {
		if (!(event.getEntity() instanceof ServerPlayer player) || player.connection == null) return;
		Entity target = event.getTarget();
		if (target.level() != player.level()) return;
		View view = view(player);
		int tick = player.server.getTickCount();
		if (view.lastTracking != tick) {
			view.lastTracking = tick;
			// A new view sends its first snapshot anyway; an unchanged one needs no second copy before the phase.
			view.refresh(player, false);
		}
		Phase phase = TimeFields.executedPhase(target);
		if (phase.totalExecuted() > 0 || phase.owed() > 0) {
			view.send(player, List.of(new Entry(target.getId(), target.getUUID(), phase)));
		}
	}

	@SubscribeEvent
	public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) VIEWS.remove(player);
	}

	@SubscribeEvent
	public static void stopped(ServerStoppedEvent event) {
		VIEWS.clear();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void post(ServerTickEvent.Post event) {
		for (ServerLevel level : event.getServer().getAllLevels()) {
			if (level.players().isEmpty()) continue;
			for (ServerPlayer player : level.players()) {
				if (player.connection != null) view(player).refresh(player, false);
			}
			Map<ServerPlayer, List<Entry>> batches = new IdentityHashMap<>();
			LevelTickRateState.forEachEntityPhase(level, (entity, phase) -> {
				if (entity.isRemoved() || entity.level() != level) return;
				var tracked = level.getChunkSource().chunkMap.entityMap.get(entity.getId());
				if (tracked == null) return;
				Entry entry = new Entry(entity.getId(), entity.getUUID(), TimeFields.phase(phase));
				for (var connection : tracked.seenBy) {
					ServerPlayer viewer = connection.getPlayer();
					if (viewer != entity && viewer.level() == level) {
						batches.computeIfAbsent(viewer, key -> new ArrayList<>()).add(entry);
					}
				}
				if (entity instanceof ServerPlayer self && self.connection != null) {
					batches.computeIfAbsent(self, key -> new ArrayList<>()).add(entry);
				}
			});
			batches.forEach((player, entries) -> view(player).send(player, entries));
		}
	}

	private static final class View {
		final ResourceKey<Level> dimension;
		final long session = ++nextSession;
		long generation;
		int lastTracking = Integer.MIN_VALUE;
		List<Visual> previous = List.of();

		View(ResourceKey<Level> dimension) {
			this.dimension = dimension;
		}

		void refresh(ServerPlayer player, boolean tracking) {
			List<Visual> active = TimeFields.activeFor(player);
			long now = player.level().getGameTime();
			if (!previous.equals(active)) {
				// Retain a just-released field for presentation only, including an early manual release.
				Set<Object> present = new HashSet<>();
				for (Visual current : active) present.add(identity(current));
				List<Visual> next = new ArrayList<>(active);
				for (Visual old : previous) {
					if (present.contains(identity(old))) continue;
					if (!old.fading()) {
						next.add(new Visual(old.source(), old.fieldId(), old.segmentId(), old.geometry(), old.rate(),
								old.startTick(), now, old.fadeTicks(), old.absolute(), true));
					}
					else if (old.opacity(now) > 0) next.add(old);
				}
				active = List.copyOf(next);
			}
			if (!tracking && generation > 0 && previous.equals(active)) return;
			previous = active;
			generation++;
			int page = 0;
			do {
				int from = page * TrTimeFieldsPacket.PAGE_SIZE;
				int to = Math.min(from + TrTimeFieldsPacket.PAGE_SIZE, active.size());
				PacketDistributor.sendToPlayer(player, new TrTimeFieldsPacket(dimension, session, generation,
						now, page++, to == active.size(), active.subList(from, to)));
			} while (page * TrTimeFieldsPacket.PAGE_SIZE < active.size());
		}

		private static Object identity(Visual field) {
			return field.stop() ? field.segmentId() : field.fieldId();
		}

		void send(ServerPlayer player, List<Entry> entries) {
			for (int i = 0; i < entries.size(); i += TrTimePhasesPacket.PAGE_SIZE) {
				int end = Math.min(i + TrTimePhasesPacket.PAGE_SIZE, entries.size());
				PacketDistributor.sendToPlayer(player, new TrTimePhasesPacket(dimension, session, ++generation,
						entries.get(i).phase().tick(), entries.subList(i, end)));
			}
		}
	}
}
