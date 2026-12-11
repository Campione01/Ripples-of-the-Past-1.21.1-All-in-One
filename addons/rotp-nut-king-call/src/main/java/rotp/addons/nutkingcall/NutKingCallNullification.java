package rotp.addons.nutkingcall;

import rotp.addons.nutkingcall.entity.NutKingCallAttachedNailEntity;
import rotp.addons.nutkingcall.state.NailState;
import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Nut King Call's row of the Disabler table (R773).
 * <ul>
 * <li>NK1: a creature in range pinned by another user (or by nobody) is let go by the pin's own end, which takes its nail
 * and breaks the block it was nailed to; a nail or a nut stuck in a creature in range comes out as it does when pulled.
 * The nails and nuts in flight are the core's.</li>
 * </ul>
 */
@EventBusSubscriber(modid = NutKingCallAddon.MOD_ID)
public final class NutKingCallNullification {
    private NutKingCallNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity pinned : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(), living -> {
            NailState state = NailState.getExisting(living);
            return state != null && state.isPinned() && !event.isCaster(state.getPinOwnerUUID());
        })) {
            NutKingCallAttachedNailEntity.unpin(level, pinned, true);
            event.protectLanding(pinned);
        }
        for (NutKingCallAttachedNailEntity nail : level.getEntitiesOfClass(NutKingCallAttachedNailEntity.class,
                event.getRegion(), nail -> nail.isAlive() && !nail.isPinned())) {
            nail.pullOut();
        }
    }
}
