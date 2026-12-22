package rotp.core.modcompat;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.time.DailyClock;
import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/**
 * Ecliptic Seasons through the core's one-change rule (DailyClock). Its SolarDataManager counts a solar day each
 * level tick that finds the time of day gone back (updateTicks), so an accelerated span would count every day it
 * crosses and print a term message every few: while the clock is held its counter stays where the span began, and
 * when the span ends it gains one day if the clock's day changed, sent as Ecliptic sends its own. Reached by
 * reflection on its public methods, as Ecliptic is optional; any failure turns this off with one log line.
 */
@ApiStatus.Internal
public final class EclipticSeasonsDailyClock {
	private static final String MOD_ID = "eclipticseasons";
	private static final String MANAGER = "com.teamtea.eclipticseasons.common.core.solar.SolarDataManager";
	private static final String CHECKER = "com.teamtea.eclipticseasons.common.core.map.MapChecker";
	private static final String UTIL = "com.teamtea.eclipticseasons.api.util.EclipticUtil";

	private static boolean resolved;
	@Nullable private static Access access;
	private static final Map<ServerLevel, Integer> HELD_DAYS = new WeakHashMap<>();

	private EclipticSeasonsDailyClock() {}

	public static void spanStarted(MinecraftServer server) {
		Access ecliptic = access();
		if (ecliptic == null) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Object manager = ecliptic.manager(level);
			if (manager != null) {
				HELD_DAYS.put(level, ecliptic.day(manager));
			}
		}
	}

	/** Every level tick of a span, before Ecliptic's and after: no solar day counted. */
	public static void hold(ServerLevel level) {
		Access ecliptic = access();
		if (ecliptic == null) {
			return;
		}
		Integer heldDay = HELD_DAYS.get(level);
		Object manager = heldDay != null ? ecliptic.manager(level) : null;
		if (manager == null) {
			return;
		}
		if (ecliptic.day(manager) != heldDay) {
			ecliptic.setDay(manager, heldDay);
		}
		ecliptic.setTicks(manager, ecliptic.timeOfDay(level));
	}

	public static void spanEnded(MinecraftServer server, boolean dayChanged) {
		Access ecliptic = access();
		if (ecliptic == null) {
			HELD_DAYS.clear();
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Integer heldDay = HELD_DAYS.remove(level);
			Object manager = heldDay != null ? ecliptic.manager(level) : null;
			if (manager == null) {
				continue;
			}
			ecliptic.setTicks(manager, ecliptic.timeOfDay(level));
			if (dayChanged) {
				ecliptic.setDay(manager, heldDay + 1);
				ecliptic.send(manager, level);
			}
			else {
				ecliptic.setDay(manager, heldDay);
			}
		}
	}

	@Nullable
	private static Access access() {
		if (!resolved) {
			resolved = true;
			if (ModList.get() != null && ModList.get().isLoaded(MOD_ID)) {
				try {
					access = new Access();
				}
				catch (ReflectiveOperationException | RuntimeException error) {
					JojoMod.getLogger().warn("Ecliptic Seasons' solar days cannot follow the daily clock", error);
				}
			}
		}
		return access;
	}

	private static void disable(Throwable error) {
		if (access != null) {
			access = null;
			HELD_DAYS.clear();
			JojoMod.getLogger().warn("Ecliptic Seasons' solar days no longer follow the daily clock", error);
		}
	}

	private static final class Access {
		private final Method valid;
		private final Method get;
		private final Method getDay;
		private final Method setDay;
		private final Method setTicks;
		private final Method sendAndUpdate;
		@Nullable private final Method dayLength;

		private Access() throws ReflectiveOperationException {
			Class<?> manager = Class.forName(MANAGER);
			valid = Class.forName(CHECKER).getMethod("isValidDimension", Level.class);
			get = manager.getMethod("get", ServerLevel.class);
			getDay = manager.getMethod("getSolarTermsDay");
			setDay = manager.getMethod("setSolarTermsDay", int.class);
			setTicks = manager.getMethod("setSolarTermsTicks", int.class);
			sendAndUpdate = manager.getMethod("sendAndUpdate", ServerLevel.class);
			Method length;
			try {
				length = Class.forName(UTIL).getMethod("getDayLengthInMinecraft", Level.class);
			}
			catch (ReflectiveOperationException missing) {
				length = null;
			}
			dayLength = length;
		}

		// Only where Ecliptic keeps seasons: its get makes a record in any level it is asked for.
		@Nullable
		Object manager(ServerLevel level) {
			try {
				return Boolean.TRUE.equals(valid.invoke(null, level)) ? get.invoke(null, level) : null;
			}
			catch (ReflectiveOperationException | RuntimeException error) {
				disable(error);
				return null;
			}
		}

		int day(Object manager) {
			try {
				return (Integer) getDay.invoke(manager);
			}
			catch (ReflectiveOperationException | RuntimeException error) {
				disable(error);
				return 0;
			}
		}

		void setDay(Object manager, int day) {
			invoke(setDay, manager, day);
		}

		void setTicks(Object manager, int ticks) {
			invoke(setTicks, manager, ticks);
		}

		void send(Object manager, ServerLevel level) {
			invoke(sendAndUpdate, manager, level);
		}

		int timeOfDay(ServerLevel level) {
			long length = DailyClock.DAY_LENGTH;
			if (dayLength != null) {
				try {
					length = Math.max(1, (Integer) dayLength.invoke(null, level));
				}
				catch (ReflectiveOperationException | RuntimeException error) {
					LogOnce.warn(JojoMod.getLogger(), null,
							"Ecliptic Seasons did not give the day length; {} ticks are used", DailyClock.DAY_LENGTH, error);
				}
			}
			return (int) Math.floorMod(level.getDayTime(), length);
		}

		private void invoke(Method method, Object target, Object argument) {
			try {
				method.invoke(target, argument);
			}
			catch (ReflectiveOperationException | RuntimeException error) {
				disable(error);
			}
		}
	}
}
