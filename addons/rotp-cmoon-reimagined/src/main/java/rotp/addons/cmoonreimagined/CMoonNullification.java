package rotp.addons.cmoonreimagined;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.cmoonreimagined.entity.CMoonStandEntity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * C-Moon Reimagined's rows of the Disabler table (R773).
 * <ul>
 * <li>CR1: the changed gravity of every creature in range ends through the Stand that holds it, out or recalled, and the
 * core sees the creature land.</li>
 * <li>CR2: Arms Inversion ends on every creature in range but the caster.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CMoonAddon.MOD_ID)
public final class CMoonNullification {
    private CMoonNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        for (LivingEntity entity : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            if (!(entity instanceof StandEntity) && !event.isCastersOwn(entity)
                    && CMoonStandEntity.endGravityOf(entity)) {
                event.protectLanding(entity);
            }
            if (entity == event.getTarget() || !event.isCaster(entity)) {
                entity.removeEffect(CMoonAddon.ARMS_INVERSION);
            }
        }
    }
}
