package rotp.core.subsystems.time;

import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.time.DailyClock;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.modcompat.EclipticSeasonsDailyClock;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The server's {@link DailyClock}: whether an accelerated span holds it, and the day it holds. Updated at the head
 * of every server tick, before any level ticks, from the time rates in force; not saved, so a restart in the middle of
 * a span holds from the day it restarts on.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class DailyClockState {
	private static final Map<MinecraftServer, DailyClockState> STATES = new WeakHashMap<>();

	private boolean held;
	private long heldDay;
	private int gapTicks;

	public static DailyClockState of(MinecraftServer server) {
		synchronized (STATES) {
			return STATES.computeIfAbsent(server, ignored -> new DailyClockState());
		}
	}

	public boolean held() {
		return held;
	}

	public long heldDay() {
		return heldDay;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onServerTick(ServerTickEvent.Pre event) {
		of(event.getServer()).update(event.getServer());
	}

	// Ecliptic Seasons counts its own solar days on the level tick's end.
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLevelTickStart(LevelTickEvent.Pre event) {
		if (event.getLevel() instanceof ServerLevel level && of(level.getServer()).held) {
			EclipticSeasonsDailyClock.hold(level);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLevelTickEnd(LevelTickEvent.Post event) {
		if (event.getLevel() instanceof ServerLevel level && of(level.getServer()).held) {
			EclipticSeasonsDailyClock.hold(level);
		}
	}

	/** One server tick of the clock: a span starts on its first accelerated tick and ends after the gap. */
	public void update(MinecraftServer server) {
		if (accelerated(server)) {
			if (!held) {
				held = true;
				heldDay = server.overworld().getDayTime() / DailyClock.DAY_LENGTH;
				EclipticSeasonsDailyClock.spanStarted(server);
			}
			gapTicks = 0;
		}
		else if (held && ++gapTicks >= DailyClock.SPAN_GAP_TICKS) {
			held = false;
			gapTicks = 0;
			EclipticSeasonsDailyClock.spanEnded(server, heldDay != server.overworld().getDayTime() / DailyClock.DAY_LENGTH);
		}
	}

	private static boolean accelerated(MinecraftServer server) {
		if (!LevelTimeRates.hasProviders()) {
			return false;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (LevelTimeRates.rate(LevelTimeRates.Channel.TIME, level) > 1.0F) {
				return true;
			}
		}
		return false;
	}
}
