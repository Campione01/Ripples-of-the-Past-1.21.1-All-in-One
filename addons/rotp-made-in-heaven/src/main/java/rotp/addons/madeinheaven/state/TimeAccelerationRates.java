package rotp.addons.madeinheaven.state;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.customobjects.AfterimageEntity;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.level.Level;

/**
 * Legacy climbs and catch-ups still supply their original providers. The merged climb uses
 * the field for entity and chunk ticks and keeps providing the independent day-time channel.
 */
public final class TimeAccelerationRates {
    public static final ResourceLocation OWNER =
            MadeInHeavenAddon.id("time_acceleration");

    // Total day ticks per server tick, including vanilla's daylight step. Nonintegral
    // days at the top keep daylight-sensitive AI sampling different times of day.
    private static final int[] DAY_RATES = {
            257, 310, 375, 453, 547, 660, 797, 963, 1162, 1404, 1695,
            2047, 2472, 2985, 3605, 4354, 5258, 6349, 7668, 9259, 11182,
            13503, 16307, 19692, 23781, 28718, 34681, 41881, 50576, 61077, 73757
    };

    static final int TOP_PHASE = DAY_RATES.length;

    public static int dayTicksPerTick(int phase) {
        return DAY_RATES[Math.clamp(phase, 1, DAY_RATES.length) - 1];
    }

    private TimeAccelerationRates() {}

    public static void register() {
        EntityTimeRates.register(OWNER, TimeAccelerationRates::entityRate);
        LevelTimeRates.register(OWNER, TimeAccelerationRates::levelRate);
    }

    static float entityRate(Entity entity, EntityTimeRates.Channel channel) {
        return switch (channel) {
            case ENTITY_TICK -> nonLivingTickRate(entity);
            case BEING -> entity instanceof LivingEntity living
                    ? TimeLagService.beingRate(living)
                    : EntityTimeRates.NO_RATE;
            case STAND_ACTIONS -> entity instanceof LivingEntity living
                    ? TimeLagService.standActionRate(living)
                    : EntityTimeRates.NO_RATE;
            case MOTION -> entity instanceof LivingEntity living
                    ? TimeLagService.motionRate(living)
                    : EntityTimeRates.NO_RATE;
            default -> EntityTimeRates.NO_RATE;
        };
    }

    // Asked for every non-living entity of every level each server tick. The
    // climb runs the Overworld; a catch-up may run every level, governed.
    static float nonLivingTickRate(Entity entity) {
        Level level = entity.level();
        if (level.isClientSide()
                || entity instanceof LivingEntity) {
            return EntityTimeRates.NO_RATE;
        }
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        if (state.isMergedClimb() || !state.worldAccelerates() || !state.covers(level)
                || keepsOwnTime(entity)) {
            return EntityTimeRates.NO_RATE;
        }
        return state.worldTickMultiplier();
    }

    // An afterimage follows the being it echoes, in that being's time; the
    // others change nothing over time and would only spend the core's
    // budget of extra entity ticks.
    static boolean keepsOwnTime(Entity entity) {
        return entity instanceof AfterimageEntity
                || entity instanceof BlockAttachedEntity
                || entity instanceof Display
                || entity instanceof Marker
                || entity instanceof Interaction;
    }

    static float levelRate(Level level, LevelTimeRates.Channel channel) {
        TimeAccelerationState state =
                MadeInHeavenAddon.accelerationState(level);
        if (!state.active() || !state.covers(level)) {
            return LevelTimeRates.NO_RATE;
        }
        float multiplier = state.multiplier();
        if (state.isMergedClimb() && channel != LevelTimeRates.Channel.TIME) {
            return LevelTimeRates.NO_RATE;
        }
        return switch (channel) {
            case TIME -> multiplier;
            case FLUID_TICKS, BLOCK_TICKS ->
                    state.worldAccelerates()
                            ? multiplier
                            : LevelTimeRates.NO_RATE;
            case RANDOM_TICKS, BLOCK_ENTITIES ->
                    state.worldAccelerates()
                            ? state.worldTickMultiplier()
                            : LevelTimeRates.NO_RATE;
            default -> LevelTimeRates.NO_RATE;
        };
    }
}
