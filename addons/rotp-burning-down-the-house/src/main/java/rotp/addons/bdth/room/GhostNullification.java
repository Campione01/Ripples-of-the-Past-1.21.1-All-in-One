package rotp.addons.bdth.room;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.core.api.stand.StandNullificationEvent;

@EventBusSubscriber(modid = BdthAddon.MOD_ID)
public final class GhostNullification {
    private GhostNullification() {}

    @SubscribeEvent
    public static void onNullification(StandNullificationEvent.Others event) {
        GhostTransitions.cancelAffected(event);
        GhostRoomPreparation.cancelAffected(event);
        GhostCreatureVisits.returnAffected(event);
        for (AABB region : event.getRegions()) {
            for (GhostCrackEntity crack : event.getLevel().getEntitiesOfClass(GhostCrackEntity.class, region,
                    crack -> crack.isAlive() && !crack.isRoomExit() && crack.getOwnerId() != null
                            && !event.isCaster(crack.getOwnerId()) && event.isInRange(crack))) {
                if (!GhostCracks.closeActive(crack)) {
                    GhostCreatureVisits.closeEntrance(crack);
                }
            }
        }
    }

    static boolean affectsBody(StandNullificationEvent.Others event, LivingEntity body) {
        return body.level() == event.getLevel() && (event.isContact()
                ? event.getContactBodies().stream().anyMatch(touched -> touched == body)
                : event.isInRange(body));
    }
}
