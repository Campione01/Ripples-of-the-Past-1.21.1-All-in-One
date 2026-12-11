package rotp.addons.highwaystar;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.highwaystar.entity.HighwayStarRoomEntity;
import rotp.addons.highwaystar.entity.HighwayStarSoleEntity;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Highway Star's rows of the Disabler table (R773): HS1, the Rooms of other owners; HS2, their Soles. Both keep their
 * owner's id and are neither living Stands nor traceable, so isCastersOwn cannot tell them: the id is tested.
 */
@EventBusSubscriber(modid = HighwayStarAddon.MOD_ID)
public final class HighwayStarNullification {
    private HighwayStarNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        // The Room's own removal clears its owner's reference and ends the view of the one it had taken.
        for (HighwayStarRoomEntity room : level.getEntitiesOfClass(HighwayStarRoomEntity.class, event.getRegion(),
                room -> !room.isRemoved() && !event.isCaster(room.getOwnerUUID()))) {
            room.discard();
        }
        for (HighwayStarSoleEntity sole : level.getEntitiesOfClass(HighwayStarSoleEntity.class, event.getRegion(),
                sole -> !sole.isRemoved() && !event.isCaster(sole.getOwnerUUID()))) {
            sole.discard();
        }
    }
}
