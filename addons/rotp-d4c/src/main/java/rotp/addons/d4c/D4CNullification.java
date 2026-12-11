package rotp.addons.d4c;

import java.util.List;

import rotp.addons.d4c.entity.D4CAnnihilationCloneEntity;
import rotp.addons.d4c.entity.D4CMarkerEntity;
import rotp.addons.d4c.entity.D4CMinionEntity;
import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * D4C's rows of the Disabler table (R773), on the core's Stand nullification:
 * <ul>
 * <li>D1: another user's Annihilation Mark on a creature in range is lifted.</li>
 * <li>D2, D3, D4: another user's annihilation clones, minions and flags in range are discarded.</li>
 * <li>D6: Love Train of another user in range ends by its manual exit (the Saint Corpse comes back), and its light
 * wall with it. It runs before the core's clear, which would take the effects away without the corpse.</li>
 * <li>D5: parallel world travel is a route; whoever is in a parallel world would be stranded, so it stays.</li>
 * </ul>
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CNullification {
    private D4CNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (ServerPlayer owner : List.copyOf(level.players())) {
            if (!event.isCaster(owner)) {
                D4CPhase2BService.liftMarkOnTargetIn(owner, event::isInRange);
            }
        }
        for (D4CAnnihilationCloneEntity clone : level.getEntitiesOfClass(D4CAnnihilationCloneEntity.class,
                event.getRegion(), clone -> clone.isAlive() && !event.isCaster(clone.ownerId()))) {
            clone.endByNullification();
        }
        for (D4CMinionEntity minion : level.getEntitiesOfClass(D4CMinionEntity.class, event.getRegion(),
                minion -> minion.isAlive() && !event.isCaster(minion.profileId()))) {
            minion.discard();
        }
        for (D4CMarkerEntity marker : level.getEntitiesOfClass(D4CMarkerEntity.class, event.getRegion(),
                marker -> marker.isAlive() && !event.isCaster(marker.ownerId()))) {
            marker.discard();
        }
        for (LivingEntity user : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                user -> user.isAlive() && !event.isCastersOwn(user) && (user.hasEffect(D4CAddon.LOVE_TRAIN)
                        || user.hasEffect(D4CAddon.LOVE_TRAIN_LIGHT_WALL)))) {
            D4CPhase2BService.endLoveTrainByNullification(user);
        }
    }
}
