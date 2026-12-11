package rotp.addons.neo_stand;

import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.neo_stand.ability.BulletTimeService;
import rotp.addons.neo_stand.ability.CircleKnivesAbility;
import rotp.addons.neo_stand.entity.PlantAttackEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Neo Stand's rows of the Disabler table (R773), on the core's Stand nullification (Gold Experience Requiem's Disabler):
 * <ul>
 * <li>NS1 (time): another user's bullet time whose field (192 blocks around where it began) meets the range ends, as its
 * cancel key ends it.</li>
 * <li>NS2: another owner's plant attack in range, and the knives of a circle not yet let fly, go.</li>
 * </ul>
 */
@EventBusSubscriber(modid = NeoStandAddon.MOD_ID)
public final class NeoStandNullification {
    private NeoStandNullification() {}

    @SubscribeEvent
    public static void onTime(StandNullificationEvent.Time event) {
        ServerLevel level = event.getLevel();
        for (UUID owner : BulletTimeService.ownersOfFieldsMeeting(level, event.getRegion())) {
            if (!event.isCaster(owner)) {
                BulletTimeService.cancel(level, owner);
            }
        }
    }

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (PlantAttackEntity plant : level.getEntitiesOfClass(PlantAttackEntity.class, event.getRegion(),
                plant -> !plant.isRemoved() && !event.isCastersOwn(level.getEntity(plant.getOwnerId())))) {
            plant.discard();
        }
        for (Entity knife : level.getEntities((Entity) null, event.getRegion(),
                knife -> CircleKnivesAbility.isDelayedKnife(knife) && !event.isCastersOwn(knife))) {
            knife.discard();
        }
    }
}
