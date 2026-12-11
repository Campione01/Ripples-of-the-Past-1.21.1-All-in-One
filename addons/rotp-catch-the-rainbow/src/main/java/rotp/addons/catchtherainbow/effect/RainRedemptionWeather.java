package rotp.addons.catchtherainbow.effect;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rotp.addons.catchtherainbow.CatchTheRainbowAddon;
import rotp.addons.catchtherainbow.ability.RainRedemptionAbility;
import rotp.core.api.stand.WorldEffects;

/** The weather timer set by the last Rain Redemption in a dimension. */
@EventBusSubscriber(modid = CatchTheRainbowAddon.MOD_ID)
public final class RainRedemptionWeather {
    private static final Map<ServerLevel, RainRedemptionWeather> ACTIVE = new IdentityHashMap<>();
    private static final WorldEffects.Bounds WEATHER_BOUNDS = new WorldEffects.Bounds(0, 2);
    private static final WeatherState NATURAL_RESTART = new WeatherState(0, 0, 0, false, false);

    private final String id = UUID.randomUUID().toString();
    private final LivingEntity owner;
    private final MobEffectInstance redemption;
    private final WeatherState priorWeather;
    private Weather weather;
    private int remaining;
    private long lastGameTime;
    private boolean weatherCycle;
    private boolean clearTimersStarted;

    private RainRedemptionWeather(LivingEntity owner, MobEffectInstance redemption, WeatherState priorWeather) {
        this.owner = owner;
        this.redemption = redemption;
        this.priorWeather = priorWeather;
    }

    public static void register() {
        WorldEffects.register(CatchTheRainbowAddon.MOD_ID, RainRedemptionWeather::list);
    }

    static void start(ServerLevel level, LivingEntity owner, MobEffectInstance redemption) {
        int duration = RainRedemptionAbility.DURATION_TICKS;
        if (!(level.getLevelData() instanceof ServerLevelData data)
                || data instanceof DerivedLevelData || !level.dimensionType().hasSkyLight()) {
            Weather.RAIN.apply(level, duration);
            return;
        }

        RainRedemptionWeather previous = current(level);
        WeatherState prior = previous != null ? previous.priorWeather : WeatherState.read(data);
        if (WorldEffects.list(level).stream().anyMatch(entry -> entry.type() == WorldEffects.Type.WEATHER
                && !entry.key().modId().equals(CatchTheRainbowAddon.MOD_ID))) {
            // A displaced Stand's timer is no longer a native weather baseline.
            prior = NATURAL_RESTART;
        }
        RainRedemptionWeather occurrence = new RainRedemptionWeather(owner, redemption, prior);
        occurrence.apply(level, Weather.RAIN, duration);
        ACTIVE.put(level, occurrence);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeLevelTick(LevelTickEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level) {
            RainRedemptionWeather occurrence = current(level);
            if (occurrence != null) {
                occurrence.weatherCycle = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
        }
    }

    private static List<WorldEffects.Effect> list(ServerLevel level) {
        RainRedemptionWeather occurrence = current(level);
        return occurrence == null ? List.of() : List.of(new WorldEffects.Effect(occurrence.id, occurrence.owner,
                WorldEffects.Type.WEATHER, Component.translatable("effect.rotp_ctr.rain_redemption_effect"),
                new WorldEffects.Magnitude(occurrence.weather.ordinal(), "weather"), WEATHER_BOUNDS,
                by -> occurrence.cancel(level), (by, value) -> occurrence.alter(level, value)));
    }

    private static @Nullable RainRedemptionWeather current(ServerLevel level) {
        RainRedemptionWeather occurrence = ACTIVE.get(level);
        if (occurrence != null && !occurrence.matchesWeather(level)) {
            ACTIVE.remove(level);
            return null;
        }
        return occurrence;
    }

    private boolean matchesWeather(ServerLevel level) {
        long time = level.getGameTime();
        long elapsed = time - lastGameTime;
        if (elapsed < 0 || elapsed > 1) {
            return false;
        }
        if (elapsed != 0 && weatherCycle) {
            remaining--;
            clearTimersStarted = true;
        }
        lastGameTime = time;
        int clearTicks = weather == Weather.CLEAR ? remaining : 0;
        int precipitationTicks = weather == Weather.CLEAR ? (clearTimersStarted ? 1 : 0) : remaining;
        ServerLevelData data = (ServerLevelData) level.getLevelData();
        // An external weather write can replace the countdown without changing the rain or thunder flags.
        return remaining > 0 && data.getClearWeatherTime() == clearTicks
                && data.getRainTime() == precipitationTicks && data.getThunderTime() == precipitationTicks
                && data.isRaining() == (weather != Weather.CLEAR) && data.isThundering() == (weather == Weather.THUNDER);
    }

    private void apply(ServerLevel level, Weather weather, int ticks) {
        weather.apply(level, ticks);
        this.weather = weather;
        remaining = ticks;
        lastGameTime = level.getGameTime();
        weatherCycle = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        clearTimersStarted = false;
    }

    private boolean alter(ServerLevel level, double value) {
        if (value != Math.rint(value)) {
            return false;
        }
        Weather requested = Weather.values()[(int) value];
        if (requested != weather) {
            apply(level, requested, remaining);
        }
        return true;
    }

    private boolean cancel(ServerLevel level) {
        if (!ACTIVE.remove(level, this)) {
            return false;
        }
        priorWeather.restore((ServerLevelData) level.getLevelData());
        if (owner.isAlive() && owner.getEffect(CatchTheRainbowAddon.RAIN_REDEMPTION_EFFECT) == redemption) {
            RainRedemptionEffect.endWithoutKill(owner);
        }
        return true;
    }

    // The ordinal is the weather magnitude advertised to WorldEffects consumers.
    private enum Weather {
        CLEAR, RAIN, THUNDER;

        void apply(ServerLevel level, int ticks) {
            level.setWeatherParameters(this == CLEAR ? ticks : 0, this == CLEAR ? 0 : ticks,
                    this != CLEAR, this == THUNDER);
        }
    }

    private record WeatherState(int clear, int rain, int thunder, boolean raining, boolean thundering) {
        static WeatherState read(ServerLevelData data) {
            return new WeatherState(data.getClearWeatherTime(), data.getRainTime(), data.getThunderTime(),
                    data.isRaining(), data.isThundering());
        }

        void restore(ServerLevelData data) {
            data.setClearWeatherTime(clear);
            data.setRainTime(rain);
            data.setThunderTime(thunder);
            data.setRaining(raining);
            data.setThundering(thundering);
        }
    }
}
