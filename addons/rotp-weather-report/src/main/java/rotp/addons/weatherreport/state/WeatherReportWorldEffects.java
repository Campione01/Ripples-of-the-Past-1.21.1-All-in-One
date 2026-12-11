package rotp.addons.weatherreport.state;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import rotp.addons.weatherreport.WeatherReportAddon;
import rotp.addons.weatherreport.network.WeatherChoice;
import rotp.core.api.stand.WorldEffects;

/** Ownership of the weather parameters written by an authenticated Change Weather selection. */
public final class WeatherReportWorldEffects {
    private static final WorldEffects.Bounds WEATHER_TYPES = new WorldEffects.Bounds(
            WeatherChoice.CLEAR.networkId(), WeatherChoice.THUNDER.networkId());
    private static final WeatherState NATURAL_RESTART = new WeatherState(0, 0, 0, false, false);
    private static final Map<ServerLevel, Cast> CASTS = new WeakHashMap<>();

    private WeatherReportWorldEffects() {}

    public static void register() {
        WorldEffects.register(WeatherReportAddon.MOD_ID, WeatherReportWorldEffects::list);
    }

    public static void apply(ServerPlayer user, UUID sessionId, WeatherChoice choice) {
        ServerLevel level = user.serverLevel();
        ServerLevelData data = weatherData(level);
        if (data instanceof DerivedLevelData || !level.dimensionType().hasSkyLight()) {
            choice.apply(level);
            return;
        }

        Cast previous = currentCast(level);
        WeatherState natural = previous != null ? previous.natural : underlyingWeather(level, data);
        choice.apply(level);
        CASTS.put(level, new Cast(sessionId, user.getUUID(), choice, natural, WeatherState.capture(data)));
    }

    private static WeatherState underlyingWeather(ServerLevel level, ServerLevelData data) {
        boolean foreignOverride = WorldEffects.list(level).stream().anyMatch(entry ->
                entry.type() == WorldEffects.Type.WEATHER && !entry.key().modId().equals(WeatherReportAddon.MOD_ID));
        // A foreign override loses ownership on this write. Do not restore its forced weather on cancel.
        return foreignOverride ? NATURAL_RESTART : WeatherState.capture(data);
    }

    private static List<WorldEffects.Effect> list(ServerLevel level) {
        Cast cast = currentCast(level);
        if (cast == null) {
            return List.of();
        }
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(cast.owner);
        if (owner == null && level.getPlayerByUUID(cast.owner) instanceof ServerPlayer local) {
            owner = local;
        }
        return List.of(new WorldEffects.Effect(cast.id.toString(), owner, WorldEffects.Type.WEATHER,
                Component.translatableWithFallback("rotp_wr.ability.change_weather", "Change Weather"),
                new WorldEffects.Magnitude(cast.choice.networkId(), "weather"), WEATHER_TYPES,
                by -> cancel(level, cast), (by, value) -> alter(level, cast, value)));
    }

    private static boolean cancel(ServerLevel level, Cast cast) {
        if (currentCast(level) != cast) {
            return false;
        }
        release(level);
        cast.natural.restore(weatherData(level));
        return true;
    }

    private static boolean alter(ServerLevel level, Cast cast, double value) {
        if (value != Math.rint(value) || currentCast(level) != cast) {
            return false;
        }
        WeatherChoice choice = WeatherChoice.fromNetworkId((byte) value).orElse(null);
        if (choice == null || choice == cast.choice) {
            return false;
        }
        int remaining = cast.expected.remaining(cast.choice);
        level.setWeatherParameters(choice == WeatherChoice.CLEAR ? remaining : 0,
                choice == WeatherChoice.CLEAR ? 0 : remaining,
                choice != WeatherChoice.CLEAR, choice == WeatherChoice.THUNDER);
        cast.choice = choice;
        cast.expected = WeatherState.capture(weatherData(level));
        CASTS.put(level, cast);
        return true;
    }

    /** Explicit ServerLevel weather writes replace the cast even when the fields are identical. */
    public static void release(ServerLevel level) {
        CASTS.remove(level);
    }

    public static void beforeWeatherCycle(ServerLevel level) {
        currentCast(level);
    }

    public static void afterWeatherCycle(ServerLevel level) {
        Cast cast = CASTS.get(level);
        if (cast != null) {
            WeatherState weather = WeatherState.capture(weatherData(level));
            if (weather.remaining(cast.choice) > 0) {
                cast.expected = weather;
            }
            else {
                release(level);
            }
        }
    }

    private static Cast currentCast(ServerLevel level) {
        Cast cast = CASTS.get(level);
        if (cast != null && !cast.expected.matches(weatherData(level))) {
            // A direct edit also replaces the cast when it changes the native state.
            release(level);
            return null;
        }
        return cast;
    }

    private static ServerLevelData weatherData(ServerLevel level) {
        return (ServerLevelData) level.getLevelData();
    }

    private static final class Cast {
        private final UUID id;
        private final UUID owner;
        private final WeatherState natural;
        private WeatherChoice choice;
        private WeatherState expected;

        private Cast(UUID id, UUID owner, WeatherChoice choice, WeatherState natural, WeatherState expected) {
            this.id = id;
            this.owner = owner;
            this.natural = natural;
            this.choice = choice;
            this.expected = expected;
        }
    }

    private record WeatherState(int clearTime, int rainTime, int thunderTime, boolean raining, boolean thundering) {
        private static WeatherState capture(ServerLevelData data) {
            return new WeatherState(data.getClearWeatherTime(), data.getRainTime(), data.getThunderTime(),
                    data.isRaining(), data.isThundering());
        }

        private boolean matches(ServerLevelData data) {
            return clearTime == data.getClearWeatherTime() && rainTime == data.getRainTime()
                    && thunderTime == data.getThunderTime() && raining == data.isRaining()
                    && thundering == data.isThundering();
        }

        private int remaining(WeatherChoice choice) {
            return choice == WeatherChoice.CLEAR ? clearTime : Math.min(rainTime, thunderTime);
        }

        private void restore(ServerLevelData data) {
            data.setClearWeatherTime(clearTime);
            data.setRainTime(rainTime);
            data.setThunderTime(thunderTime);
            data.setRaining(raining);
            data.setThundering(thundering);
        }
    }
}
