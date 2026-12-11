package rotp.addons.speedking;

import java.util.List;

import rotp.addons.speedking.state.SpeedKingState;
import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Speed King's rows of the Disabler table (R773), on the core's Stand nullification:
 * <ul>
 * <li>SK1: the heat vision's leases of other users on creatures in range are let go (the glow and the team go back),
 * and the heat traps of other users in range are cleared. The user's own lease on creatures out of range, and a user
 * who is in range with a trap out of it, stay: the thing that carries the state decides.</li>
 * </ul>
 */
@EventBusSubscriber(modid = SpeedKingAddon.MOD_ID)
public final class SpeedKingNullification {
    private SpeedKingNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                target -> target.hasData(SpeedKingAddon.HEAT_VISION_TARGET_STATE)
                        && SpeedKingAddon.heatVisionTargetState(target).hasLeases())) {
            SpeedKingService.releaseHeatVisionLeases(target, owner -> !event.isCaster(owner));
        }
        String dimension = level.dimension().location().toString();
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (event.isCaster(player) || !player.hasData(SpeedKingAddon.STATE)) {
                continue;
            }
            SpeedKingState state = SpeedKingAddon.state(player);
            if (state.hasHeatTrap() && state.heatTrapDimension().equals(dimension)
                    && event.isInRange(state.heatTrapPos()) && state.clearHeatTrap()) {
                SpeedKingService.sync(player);
            }
        }
    }
}
