package rotp.addons.twoh.worldrules.compat;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.Bindings;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.Branch;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.Hook;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.HookFailure;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

import static rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.WEATHER_STORAGE_KEY;
import static rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.field;
import static rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.method;

/** Optional, guarded host operations. Prepared operations run on the server thread after payment. */
public final class WorldRuleAdapters {
    private static final String ECLIPTIC = "eclipticseasons";
    private static final String STARLIGHT = "eternal_starlight";
    private static final String ES = "cn/leolezury/eternalstarlight/common/";
    private static final String ECS = "com/teamtea/eclipticseasons/";
    private static final String LEVEL = "Lnet/minecraft/world/level/Level;";
    private static final String SERVER_LEVEL = "Lnet/minecraft/server/level/ServerLevel;";
    private static final String SOLAR_MANAGER = ECS + "common/core/solar/SolarDataManager";
    private static final String SOLAR_TERM = ECS + "api/constant/solar/SolarTerm";
    private static final String REGISTRY_OBJECT = ES + "platform/registry/RegistryObject";
    private static final String WEATHER = ES + "weather/AbstractWeather";
    private static final String WEATHERS = ES + "weather/Weathers";
    private static final String WEATHER_INSTANCE = ES + "weather/WeatherInstance";
    private static final int TERMS_PER_YEAR = 24;
    private static final ResourceLocation STARLIGHT_LOCATION = ResourceLocation.fromNamespaceAndPath(STARLIGHT, "starlight");

    private static final Hook DAILY_CLOCK = method("jojo_ripples", "rotp/core/api/time/DailyClock",
            "isHeld", "(" + LEVEL + ")Z", true);
    private static final Hook VALID_SEASON_DIMENSION = method(ECLIPTIC, ECS + "common/core/map/MapChecker",
            "isValidDimension", "(" + LEVEL + ")Z", true);
    private static final Hook SOLAR_DATA = method(ECLIPTIC, ECS + "common/core/SolarHolders",
            "getSaveDataLazy", "(" + LEVEL + ")Ljava/util/Optional;", true);
    private static final Hook SOLAR_DAY =
            method(ECLIPTIC, SOLAR_MANAGER, "getSolarTermsDay", "()I", false);
    private static final Hook TERM_DAYS =
            method(ECLIPTIC, SOLAR_MANAGER, "getSolarTermLastingDays", "()I", false);
    private static final Hook SET_SOLAR_DAY =
            method(ECLIPTIC, SOLAR_MANAGER, "setSolarTermsDay", "(I)V", false);
    private static final Hook SYNC_SOLAR_DAY =
            method(ECLIPTIC, SOLAR_MANAGER, "sendAndUpdate", "(" + SERVER_LEVEL + ")V", false);
    private static final Hook SPRING =
            field(ECLIPTIC, SOLAR_TERM, "BEGINNING_OF_SPRING", "L" + SOLAR_TERM + ";", true);
    private static final Hook SUMMER =
            field(ECLIPTIC, SOLAR_TERM, "BEGINNING_OF_SUMMER", "L" + SOLAR_TERM + ";", true);
    private static final Hook AUTUMN =
            field(ECLIPTIC, SOLAR_TERM, "BEGINNING_OF_AUTUMN", "L" + SOLAR_TERM + ";", true);
    private static final Hook WINTER =
            field(ECLIPTIC, SOLAR_TERM, "BEGINNING_OF_WINTER", "L" + SOLAR_TERM + ";", true);
    static final List<Hook> SEASON_HOOKS = List.of(DAILY_CLOCK, VALID_SEASON_DIMENSION, SOLAR_DATA, SOLAR_DAY,
            TERM_DAYS, SET_SOLAR_DAY, SYNC_SOLAR_DAY, SPRING, SUMMER, AUTUMN, WINTER);

    private static final Hook STARLIGHT_DIMENSION =
            field(STARLIGHT, ES + "data/ESDimensions", "STARLIGHT_KEY", "Lnet/minecraft/resources/ResourceKey;", true);
    private static final Hook METEOR_SHOWER =
            field(STARLIGHT, ES + "registry/ESWeathers", "METEOR_SHOWER", "L" + REGISTRY_OBJECT + ";", true);
    private static final Hook AURORA =
            field(STARLIGHT, ES + "registry/ESWeathers", "AURORA", "L" + REGISTRY_OBJECT + ";", true);
    private static final Hook REGISTRY_GET = method(STARLIGHT, REGISTRY_OBJECT, "get", "()Ljava/lang/Object;", false);
    private static final Hook REGISTRY_ID =
            method(STARLIGHT, REGISTRY_OBJECT, "getId", "()Lnet/minecraft/resources/ResourceLocation;", false);
    private static final Hook WEATHER_DATA = method(STARLIGHT, ES + "util/ESWeatherUtil", "getOrCreateWeathers",
            "(" + SERVER_LEVEL + ")L" + WEATHERS + ";", true).checkWeatherStorage();
    private static final Hook WEATHER_FACTORY = method(STARLIGHT, WEATHERS, "factory",
            "(" + SERVER_LEVEL + ")Lnet/minecraft/world/level/saveddata/SavedData$Factory;", true);
    private static final Hook ACTIVE_WEATHER =
            method(STARLIGHT, WEATHERS, "getActiveWeather", "()Ljava/util/Optional;", false);
    private static final Hook SET_ACTIVE_WEATHER =
            method(STARLIGHT, WEATHERS, "setActiveWeather", "(L" + WEATHER + ";I)V", false);
    private static final Hook WEATHER_PROPERTIES =
            method(STARLIGHT, WEATHER, "weatherProperties", "()L" + WEATHER + "$Properties;", false);
    private static final Hook WEATHER_DURATION = method(STARLIGHT, WEATHER + "$Properties",
            "duration", "()Lnet/minecraft/util/valueproviders/IntProvider;", false);
    private static final Hook ACTIVE_WEATHER_TYPE =
            method(STARLIGHT, WEATHER_INSTANCE, "getWeather", "()L" + WEATHER + ";", false);
    private static final Hook ACTIVE_WEATHER_DURATION =
            field(STARLIGHT, WEATHER_INSTANCE, "currentDuration", "I", false);
    private static final Hook STOP_WEATHER = method(STARLIGHT, WEATHER_INSTANCE, "stop", "()V", false);
    static final List<Hook> WEATHER_HOOKS = List.of(STARLIGHT_DIMENSION, METEOR_SHOWER, AURORA, REGISTRY_GET, REGISTRY_ID,
            WEATHER_DATA, WEATHER_FACTORY, ACTIVE_WEATHER, SET_ACTIVE_WEATHER, WEATHER_PROPERTIES, WEATHER_DURATION,
            ACTIVE_WEATHER_TYPE, ACTIVE_WEATHER_DURATION, STOP_WEATHER);

    private static final Branch SEASON = newSeasonBranch();
    private static final Branch STARLIGHT_WEATHER = newWeatherBranch();

    private WorldRuleAdapters() {}

    static Branch newSeasonBranch() {
        return new Branch("ecliptic_season_set", ECLIPTIC, SEASON_HOOKS);
    }

    static Branch newWeatherBranch() {
        return new Branch("starlight_weather_set", STARLIGHT, WEATHER_HOOKS);
    }

    public static boolean installed(Handler handler) {
        Branch branch = branch(handler);
        return branch != null && branch.bindings() != null;
    }

    /** Page availability has no weather SavedData lookup or world mutation. */
    public static boolean available(ServerLevel level, Handler handler) {
        return switch (handler) {
            case ECLIPTIC_SEASON_SET -> seasonAvailable(level, SEASON);
            case STARLIGHT_WEATHER_SET -> weatherAvailable(level.dimension(), STARLIGHT_WEATHER);
            default -> false;
        };
    }

    static boolean seasonAvailable(ServerLevel level, Branch branch) {
        Bindings hooks = branch.bindings();
        if (hooks == null) {
            return false;
        }
        try {
            Object solar = solarData(level, hooks);
            return solar != null && (int) hooks.call(SOLAR_DAY, solar) >= 0
                    && (int) hooks.call(TERM_DAYS, solar) > 0;
        }
        catch (HookFailure failure) {
            branch.disable(failure);
            return false;
        }
    }

    static boolean weatherAvailable(ResourceKey<Level> dimension, Branch branch) {
        Bindings hooks = branch.bindings();
        if (hooks == null) {
            return false;
        }
        try {
            return starlightDimension(dimension, hooks);
        }
        catch (HookFailure failure) {
            branch.disable(failure);
            return false;
        }
    }

    @Nullable
    public static Runnable prepare(ServerLevel level, Handler handler, String option) {
        Branch branch = branch(handler);
        Bindings hooks = branch == null ? null : branch.bindings();
        if (hooks == null || option == null) {
            return null;
        }
        try {
            Runnable commit = handler == Handler.ECLIPTIC_SEASON_SET
                    ? prepareSeason(level, hooks, option)
                    : prepareWeather(level, hooks, option);
            if (commit == null) {
                return null;
            }
            return () -> {
                try {
                    commit.run();
                }
                catch (HookFailure failure) {
                    branch.disable(failure);
                    throw failure;
                }
            };
        }
        catch (HookFailure failure) {
            branch.disable(failure);
            return null;
        }
    }

    @Nullable
    private static Branch branch(Handler handler) {
        return switch (handler) {
            case ECLIPTIC_SEASON_SET -> SEASON;
            case STARLIGHT_WEATHER_SET -> STARLIGHT_WEATHER;
            default -> null;
        };
    }

    @Nullable
    private static Object solarData(ServerLevel level, Bindings hooks) {
        if (!(boolean) hooks.call(VALID_SEASON_DIMENSION, level) || (boolean) hooks.call(DAILY_CLOCK, level)) {
            return null;
        }
        if (hooks.call(SOLAR_DATA, level) instanceof Optional<?> initialized) {
            return initialized.orElse(null);
        }
        throw new HookFailure(SOLAR_DATA, "expected an Optional solar calendar");
    }

    @Nullable
    private static Runnable prepareSeason(ServerLevel level, Bindings hooks, String option) {
        Hook term = switch (option) {
            case "ecliptic_spring" -> SPRING;
            case "ecliptic_summer" -> SUMMER;
            case "ecliptic_autumn" -> AUTUMN;
            case "ecliptic_winter" -> WINTER;
            default -> null;
        };
        if (term == null) {
            return null;
        }
        Object solar = solarData(level, hooks);
        if (solar == null) {
            return null;
        }
        int previous = (int) hooks.call(SOLAR_DAY, solar);
        int termDays = (int) hooks.call(TERM_DAYS, solar);
        if (!(hooks.call(term) instanceof Enum<?> season)) {
            throw new HookFailure(term, "season constant is not an enum value");
        }
        int target = seasonDay(previous, termDays, season.ordinal());
        return target < 0 ? null : () -> setSeason(level, hooks, solar, previous, target);
    }

    static int seasonDay(int previous, int termDays, int ordinal) {
        if (previous < 0 || termDays <= 0 || ordinal < 0 || ordinal >= TERMS_PER_YEAR) {
            return -1;
        }
        long yearDays = (long) TERMS_PER_YEAR * termDays;
        long target = previous - previous % yearDays + (long) ordinal * termDays;
        return target <= Integer.MAX_VALUE ? (int) target : -1;
    }

    private static void setSeason(ServerLevel level, Bindings hooks, Object solar, int previous, int target) {
        if (solarData(level, hooks) != solar || (int) hooks.call(SOLAR_DAY, solar) != previous) {
            throw new IllegalStateException("Ecliptic Seasons state changed before commit");
        }
        try {
            hooks.call(SET_SOLAR_DAY, solar, target);
            hooks.call(SYNC_SOLAR_DAY, solar, level);
            if ((int) hooks.call(SOLAR_DAY, solar) != target) {
                throw new IllegalStateException("Ecliptic Seasons did not retain the selected solar day");
            }
        }
        catch (RuntimeException failure) {
            try {
                if ((int) hooks.call(SOLAR_DAY, solar) != previous) {
                    hooks.call(SET_SOLAR_DAY, solar, previous);
                    hooks.call(SYNC_SOLAR_DAY, solar, level);
                }
            }
            catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
    }

    private static boolean starlightDimension(ResourceKey<Level> dimension, Bindings hooks) {
        return dimension.location().equals(STARLIGHT_LOCATION)
                && dimension.equals(hooks.call(STARLIGHT_DIMENSION));
    }

    @Nullable
    private static Runnable prepareWeather(ServerLevel level, Bindings hooks, String option) {
        Hook registryHook = switch (option) {
            case "starlight_meteor_shower" -> METEOR_SHOWER;
            case "starlight_aurora" -> AURORA;
            default -> null;
        };
        if (registryHook == null || !starlightDimension(level.dimension(), hooks)) {
            return null;
        }
        Object registered = hooks.call(registryHook);
        String path = registryHook == METEOR_SHOWER ? "meteor_shower" : "aurora";
        if (!ResourceLocation.fromNamespaceAndPath(STARLIGHT, path).equals(hooks.call(REGISTRY_ID, registered))) {
            return null;
        }
        Object weather = hooks.call(REGISTRY_GET, registered);
        if (!hooks.acceptsReceiver(WEATHER_PROPERTIES, weather)) {
            return null;
        }
        Object properties = hooks.call(WEATHER_PROPERTIES, weather);
        if (!(hooks.call(WEATHER_DURATION, properties) instanceof IntProvider duration)
                || duration.getMinValue() <= 0 || duration.getMaxValue() < duration.getMinValue()) {
            return null;
        }
        // Match the guarded host storage lookup without creating or marking SavedData dirty.
        if (!(hooks.call(WEATHER_FACTORY, level) instanceof SavedData.Factory<?> factory)) {
            throw new HookFailure(WEATHER_FACTORY, "expected a weather SavedData factory");
        }
        SavedData existing = level.getDataStorage().get(factory, WEATHER_STORAGE_KEY);
        if (existing != null && activeWeather(hooks, existing).isPresent()) {
            return null;
        }
        return () -> startWeather(level, hooks, weather, duration);
    }

    private static Optional<?> activeWeather(Bindings hooks, Object data) {
        if (hooks.call(ACTIVE_WEATHER, data) instanceof Optional<?> active) {
            return active;
        }
        throw new HookFailure(ACTIVE_WEATHER, "expected an Optional active weather");
    }

    private static void startWeather(ServerLevel level, Bindings hooks, Object weather, IntProvider provider) {
        Object data = hooks.call(WEATHER_DATA, level);
        if (activeWeather(hooks, data).isPresent()) {
            throw new IllegalStateException("Eternal Starlight weather became active before commit");
        }
        int duration = provider.sample(level.getRandom());
        if (duration < provider.getMinValue() || duration > provider.getMaxValue()) {
            throw new IllegalStateException("Eternal Starlight returned an invalid weather duration");
        }
        try {
            hooks.call(SET_ACTIVE_WEATHER, data, weather, duration);
            Object active = activeWeather(hooks, data).orElse(null);
            if (active == null || hooks.call(ACTIVE_WEATHER_TYPE, active) != weather
                    || (int) hooks.call(ACTIVE_WEATHER_DURATION, active) != duration) {
                throw new IllegalStateException("Eternal Starlight did not retain the selected weather and duration");
            }
        }
        catch (RuntimeException failure) {
            try {
                Object active = activeWeather(hooks, data).orElse(null);
                if (active != null && hooks.call(ACTIVE_WEATHER_TYPE, active) == weather) {
                    hooks.call(STOP_WEATHER, active);
                    ((SavedData) data).setDirty();
                }
            }
            catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
    }
}
