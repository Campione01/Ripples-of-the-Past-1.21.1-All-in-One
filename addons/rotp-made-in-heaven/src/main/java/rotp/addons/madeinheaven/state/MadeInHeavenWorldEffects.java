package rotp.addons.madeinheaven.state;

import java.util.List;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.ServerLevelData;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Bounds;
import rotp.core.api.stand.WorldEffects.Effect;
import rotp.core.api.stand.WorldEffects.Magnitude;
import rotp.core.api.stand.WorldEffects.Type;
import rotp.core.init.ModDataAttachmentTypes;

public final class MadeInHeavenWorldEffects {
    private MadeInHeavenWorldEffects() {}

    public static void register() {
        WorldEffects.register(MadeInHeavenAddon.MOD_ID, MadeInHeavenWorldEffects::list);
    }

    private static List<Effect> list(ServerLevel level) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
        UUID occurrence = state.occurrenceId();
        if (!state.active() || occurrence == null || !state.covers(level)) {
            return List.of();
        }
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(state.ownerUuid());
        if (owner == null || !owner.isAlive() || !TimeAccelerationService.stillOwnsStandPower(owner)
                || !state.isCatchUp() && owner.serverLevel() != level) {
            return List.of();
        }

        int multiplier = state.multiplier();
        Effect acceleration = new Effect("acceleration/" + occurrence, owner, Type.TIME_ACCELERATION,
                Component.translatable("effect.rotp_mih.time_acceleration"),
                new Magnitude(multiplier, "multiplier"), new Bounds(1, multiplier),
                by -> TimeAccelerationService.nullify(level.getServer()),
                multiplier > 1 ? (by, value) -> alterAcceleration(level, state, value) : null);
        if (!controlsWeather(level, state, owner)) {
            return List.of(acceleration);
        }
        Effect weather = new Effect("weather/" + occurrence, owner, Type.WEATHER,
                Component.translatable("effect.rotp_mih.accelerated_weather"),
                new Magnitude(weatherType(level), "weather"), new Bounds(0, 2),
                by -> {
                    state.releaseWeather();
                    return true;
                },
                (by, value) -> alterWeather(level, value));
        return List.of(acceleration, weather);
    }

    private static boolean alterAcceleration(ServerLevel level, TimeAccelerationState state, double value) {
        if (value != Math.rint(value) || !state.lowerMultiplier((int) value)) {
            return false;
        }
        var server = level.getServer();
        TimeLagService.reconcileAttributes(server.getPlayerList().getPlayers());
        TimeAccelerationService.syncAll(server, state);
        return true;
    }

    // Both climb and catch-up add weather ticks only in the Overworld.
    private static boolean controlsWeather(ServerLevel level, TimeAccelerationState state, ServerPlayer owner) {
        return state.acceleratesWeather() && state.multiplier() > 1 && level == level.getServer().overworld()
                && level.dimensionType().hasSkyLight() && level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)
                && !owner.serverLevel().getExistingData(ModDataAttachmentTypes.TIME_STOP.get())
                        .map(timeStop -> timeStop.isTimeStopped(owner)).orElse(false);
    }

    /** Weather unit codes follow the three weather command states. */
    private static int weatherType(ServerLevel level) {
        ServerLevelData data = level.getServer().getWorldData().overworldData();
        return data.isRaining() ? data.isThundering() ? 2 : 1 : 0;
    }

    private static boolean alterWeather(ServerLevel level, double value) {
        if (value != Math.rint(value) || value == weatherType(level)) {
            return false;
        }
        boolean raining = value >= 1;
        boolean thundering = value == 2;
        var duration = thundering ? ServerLevel.THUNDER_DURATION : raining ? ServerLevel.RAIN_DURATION
                : ServerLevel.RAIN_DELAY;
        int ticks = duration.sample(level.getRandom());
        level.setWeatherParameters(raining ? 0 : ticks, raining ? ticks : 0, raining, thundering);
        return true;
    }
}
