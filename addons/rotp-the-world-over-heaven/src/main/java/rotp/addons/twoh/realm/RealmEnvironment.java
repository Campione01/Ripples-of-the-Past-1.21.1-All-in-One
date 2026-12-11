package rotp.addons.twoh.realm;

import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;

/** Server-thread environment overlays owned by a single realm session. */
public final class RealmEnvironment {
    private static final int DAY_TICKS = 24_000;
    private static final int WEATHER_SET_TICKS = 6_000;

    public enum Weather {
        CLEAR, RAIN, THUNDER;

        public static Weather fromOption(String option) {
            return switch (option) {
                case "clear" -> CLEAR;
                case "rain" -> RAIN;
                case "thunder" -> THUNDER;
                default -> throw new IllegalArgumentException("Unknown realm weather: " + option);
            };
        }
    }

    public enum TimeOfDay {
        SUNRISE(0), NOON(6_000), SUNSET(12_000), MIDNIGHT(18_000);

        private final int tick;

        TimeOfDay(int tick) {
            this.tick = tick;
        }

        public static TimeOfDay fromOption(String option) {
            return switch (option) {
                case "sunrise" -> SUNRISE;
                case "noon" -> NOON;
                case "sunset" -> SUNSET;
                case "midnight" -> MIDNIGHT;
                default -> throw new IllegalArgumentException("Unknown realm time: " + option);
            };
        }
    }

    public record Snapshot(Weather weather, long dayTime, boolean weatherOverridden, boolean timeOverridden,
            boolean timeHeld) {}

    private record WeatherChange(Weather weather, long startedAt) {}

    private record TimeChange(long dayTime, long startedAt) {}

    private final NavigableMap<Long, Weather> weatherHolds = new TreeMap<>();
    private final NavigableMap<Long, Long> timeHolds = new TreeMap<>();
    private WeatherChange weatherChange;
    private TimeChange timeChange;

    public void setWeather(Weather weather, long gameTime) {
        weatherChange = new WeatherChange(Objects.requireNonNull(weather), gameTime);
    }

    public void setTime(TimeOfDay time, long gameTime, long currentDayTime) {
        long dayStart = currentDayTime - Math.floorMod(currentDayTime, DAY_TICKS);
        timeChange = new TimeChange(dayStart + Objects.requireNonNull(time).tick, gameTime);
    }

    public void holdWeather(long zoneId, Weather weather) {
        weatherHolds.put(requireZoneId(zoneId), Objects.requireNonNull(weather));
    }

    public void holdTime(long zoneId, long dayTime) {
        timeHolds.put(requireZoneId(zoneId), dayTime);
    }

    public void removeHold(long zoneId) {
        weatherHolds.remove(zoneId);
        timeHolds.remove(zoneId);
    }

    /** Holds take precedence over one-shot changes, with the newest hold winning. */
    public Snapshot snapshot(long gameTime, long baseDayTime, Weather baseWeather) {
        var weatherHold = weatherHolds.lastEntry();
        boolean weatherChanged = weatherChange != null && elapsed(gameTime, weatherChange.startedAt()) < WEATHER_SET_TICKS;
        Weather weather = weatherChanged ? weatherChange.weather() : Objects.requireNonNull(baseWeather);
        if (weatherHold != null) weather = weatherHold.getValue();

        var timeHold = timeHolds.lastEntry();
        long dayTime = timeChange == null ? baseDayTime : timeChange.dayTime() + elapsed(gameTime, timeChange.startedAt());
        if (timeHold != null) dayTime = timeHold.getValue();

        return new Snapshot(weather, dayTime, weatherHold != null || weatherChanged,
                timeHold != null || timeChange != null, timeHold != null);
    }

    private static long requireZoneId(long zoneId) {
        if (zoneId <= 0) throw new IllegalArgumentException("A realm environment hold requires a positive world-rule zone ID");
        return zoneId;
    }

    private static long elapsed(long gameTime, long startedAt) {
        return Math.max(0, gameTime - startedAt);
    }
}
