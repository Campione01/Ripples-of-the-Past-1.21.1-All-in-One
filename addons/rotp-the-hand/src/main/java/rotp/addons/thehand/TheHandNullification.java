package rotp.addons.thehand;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.thehand.state.ErasedHealthService;
import rotp.addons.thehand.state.ErasedHealthState;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The Hand's row of the Disabler table (R773), on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>TH1: the erasure another user keeps on a creature in range ends by its own clear, which gives its maximum health
 * back. It runs before the core's clear of the players' effects, which would take the effect off and leave the state to
 * the next tick's check.</li>
 * <li>A Road Roller's erasure has no end of its own and stands as a finished result.</li>
 * </ul>
 */
@EventBusSubscriber(modid = TheHandAddon.MOD_ID)
public final class TheHandNullification {
    private TheHandNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        for (LivingEntity target : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                target -> target.hasData(TheHandAddon.ERASED_HEALTH))) {
            ErasedHealthState state = TheHandAddon.erasedHealthState(target);
            if (state.sourceUser() != null && !event.isCaster(state.sourceUser())) {
                ErasedHealthService.clear(target);
            }
        }
    }
}
