package rotp.addons.wonderofu;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.wonderofu.entity.CalamityHazardAuthority;
import rotp.addons.wonderofu.entity.CarCalamityEntity;
import rotp.addons.wonderofu.entity.CarCalamityEntity.CarRemovalReason;
import rotp.addons.wonderofu.entity.WonderOfUStandEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Wonder of U's rows of the Disabler table (R773): WU1, the explosion hazards (primed TNT, creepers) another user's
 * Stand bound to itself; WU2, the calamity cars of another owner.
 */
@EventBusSubscriber(modid = WonderOfUAddon.MOD_ID)
public final class WonderOfUNullification {
    private WonderOfUNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        if (event.isTargetMode()) {
            LivingEntity target = event.getTarget();
            if (target != null) {
                endTargetCars(event, level, target.getUUID());
            }
            return;
        }
        // The Stand's hazards all end with it, as when it leaves the level; the ones in range only name the Stand.
        Set<UUID> stands = new LinkedHashSet<>();
        for (Entity hazard : level.getEntitiesOfClass(Entity.class, event.getRegion(),
                hazard -> !hazard.isRemoved() && CalamityHazardAuthority.isBound(hazard)
                        && !event.isCaster(CalamityHazardAuthority.ownerOf(hazard)))) {
            UUID stand = CalamityHazardAuthority.standOf(hazard);
            if (stand != null) {
                stands.add(stand);
            }
        }
        for (UUID stand : stands) {
            CalamityHazardAuthority.clearForStand(level, stand);
        }
        for (CarCalamityEntity car : level.getEntitiesOfClass(CarCalamityEntity.class, event.getRegion(),
                car -> car.isAlive() && !event.isCaster(car.getOwnerUuid()))) {
            car.removeWithReason(CarRemovalReason.NULLIFIED);
        }
    }

    private static void endTargetCars(StandNullificationEvent.Others event, ServerLevel level, UUID targetUuid) {
        for (CarCalamityEntity car : level.getEntities(WonderOfUAddon.CAR_CALAMITY_ENTITY.get(),
                car -> car.isAlive()
                        && targetUuid.equals(car.getTargetUuid())
                        && car.getOwnerUuid() != null
                        && !event.isProtectedOwner(car.getOwnerUuid()))) {
            car.removeWithReason(CarRemovalReason.NULLIFIED);
            if (level.getEntity(car.getOwnerUuid()) instanceof LivingEntity owner) {
                WonderOfUStandEntity.releaseCarTracking(owner, car);
            }
        }
    }
}
