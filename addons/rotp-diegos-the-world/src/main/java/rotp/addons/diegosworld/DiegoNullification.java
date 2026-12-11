package rotp.addons.diegosworld;

import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Diego's The World's rows of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>DG1: nothing keeps an owner (decision Q9): the barbed wire is a block no one owns and stays.</li>
 * <li>DG2: Bleeding keeps no owner either, so it comes off every creature in range; a player's goes in the
 * core's clear, a creature's here.</li>
 * <li>DG3: the time stop is the core's.</li>
 * </ul>
 */
@EventBusSubscriber(modid = DiegosTheWorldAddon.MOD_ID)
public final class DiegoNullification {
    private DiegoNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        for (LivingEntity creature : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            creature.removeEffect(DiegosTheWorldAddon.BLEEDING);
        }
    }
}
