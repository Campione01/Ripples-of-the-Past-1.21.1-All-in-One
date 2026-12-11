package rotp.addons.reworked;

import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Reworked's row of the Disabler table (R773), on the core's Stand nullification. RW1: Slow Burn keeps no owner, so it comes
 * off every creature in range; a player's goes in the core's clear, a creature's here. The blink modifier and the time
 * stop are the core's.
 */
@EventBusSubscriber(modid = ReworkedAddon.MOD_ID)
public final class ReworkedNullification {
    private ReworkedNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        for (LivingEntity creature : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            creature.removeEffect(ReworkedAddon.SLOW_BURN);
        }
    }
}
