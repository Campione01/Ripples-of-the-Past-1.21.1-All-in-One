package rotp.addons.shadowtheworld;

import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Shadow The World's rows of the Disabler table (R773), on the core's Stand nullification:
 * <ul>
 * <li>SH1: Knockdown on the creatures in range is removed by its own end (a mob gets its AI back, the pose and the
 * slowness it put on go). The effect keeps no owner, so it ends on every creature in range but the caster.</li>
 * <li>SH2: the stop is the core's; the knives are the core's real items and stay.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ShadowTheWorldAddon.MOD_ID)
public final class ShadowTheWorldNullification {
    private ShadowTheWorldNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        for (LivingEntity entity : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                entity -> (entity == event.getTarget() || !event.isCaster(entity))
                        && entity.hasEffect(ShadowTheWorldAddon.KNOCKDOWN))) {
            entity.removeEffect(ShadowTheWorldAddon.KNOCKDOWN);
        }
    }
}
