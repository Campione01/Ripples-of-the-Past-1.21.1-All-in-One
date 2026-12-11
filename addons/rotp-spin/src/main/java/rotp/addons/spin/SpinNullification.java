package rotp.addons.spin;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Spin's row of the Disabler table (R773), on the core's Stand nullification (Gold Experience Requiem's Disabler). Spin is a
 * player power and stays, but Ball Breaker is a Stand: its Senescence comes off the creatures in range. The effect keeps no
 * owner, so it goes from all of them.
 */
@EventBusSubscriber(modid = SpinAddon.MOD_ID)
public final class SpinNullification {
    private SpinNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        for (LivingEntity creature : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            creature.removeEffect(SpinAddon.SENESCENCE);
        }
    }
}
