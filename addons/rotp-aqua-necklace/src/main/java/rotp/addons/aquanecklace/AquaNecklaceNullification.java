package rotp.addons.aquanecklace;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.aquanecklace.entity.AquaNecklaceEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Aqua Necklace's rows of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>AQ1: another user's Stand that is inside a host in range lets it go: the possession and the fluid guard end by the
 * Stand's own clear. The host is the affected thing, so a Stand whose host is out of range stays inside it.</li>
 * <li>AQ2: the fluid guard of another user's Stand in range goes.</li>
 * </ul>
 * The Stand of a possession rides its host, so it is searched in the range grown by the height a Stand can ride at.
 */
@EventBusSubscriber(modid = AquaNecklaceAddon.MOD_ID)
public final class AquaNecklaceNullification {
    private static final double RIDING_REACH = 4.0D;

    private AquaNecklaceNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (AquaNecklaceEntity stand : level.getEntitiesOfClass(AquaNecklaceEntity.class,
                event.getRegion().inflate(RIDING_REACH), stand -> stand.isAlive() && !event.isCastersOwn(stand))) {
            LivingEntity host = stand.getPossessedTarget();
            boolean hostInRange = event.isInRange(host);
            if (hostInRange) {
                stand.clearPossession();
            }
            if ((hostInRange || event.isInRange(stand)) && stand.isFluidGuarding()) {
                stand.setFluidGuarding(false);
            }
        }
    }
}
