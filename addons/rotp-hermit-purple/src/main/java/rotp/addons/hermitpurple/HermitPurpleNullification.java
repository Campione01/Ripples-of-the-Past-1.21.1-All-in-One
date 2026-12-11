package rotp.addons.hermitpurple;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.hermitpurple.entity.HermitGrappleVineEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Hermit Purple's row of the Disabler table (R773).
 * <ul>
 * <li>HP1: the core's sweep discards the vines of other users, and the vines' remove() makes the Stand forget them
 * (forgetHeldVine, forgetBarrier). The sweep runs after this phase, while a grapple still holds what it holds, so the
 * creature it keeps in the air, and the user a block grapple pulls through it, are asked to land here.</li>
 * </ul>
 */
@EventBusSubscriber(modid = HermitPurpleAddon.MOD_ID)
public final class HermitPurpleNullification {
    private HermitPurpleNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (HermitGrappleVineEntity vine : level.getEntitiesOfClass(
                HermitGrappleVineEntity.class,
                event.getRegion(),
                vine -> vine.isAlive() && !event.isCastersOwn(vine))) {
            LivingEntity held = vine.getEntityAttachedTo();
            if (held != null) {
                event.protectLanding(held);
            }
            if (vine.isAttachedToBlock()) {
                LivingEntity user = StandNullificationEvent.standUserOf(vine);
                if (user != null) {
                    event.protectLanding(user);
                }
            }
        }
    }
}
