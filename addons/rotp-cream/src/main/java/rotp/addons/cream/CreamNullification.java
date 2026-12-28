package rotp.addons.cream;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.cream.entity.CreamEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Cream's rows of the Disabler table (R773).
 * <ul>
 * <li>CE1: Bleeding and Weak Neck leave every creature in range but the caster's own.</li>
 * <li>CE2: the void of another user in range ends as its running out ends it, Cream out or recalled (the cooldown comes,
 * the flight and the effects of the void go, the action is cleared), and the user is handed to the core to land. The
 * effects of the void leave the creatures in range that are no user. Nothing of the void takes a creature's collision
 * away, so no one is left inside a wall.</li>
 * <li>CE3: the void places no barrier block (the registered Void Barrier is never set) and holds no chunk of its own
 * (CreamChunkTickets belongs to the game tests), so ending it leaves neither behind.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CreamAddon.MOD_ID)
public final class CreamNullification {
    private CreamNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                candidate -> candidate.isAlive()
                        && (candidate == event.getTarget() || !event.isCastersOwn(candidate)))) {
            living.removeEffect(CreamAddon.BLEEDING);
            living.removeEffect(CreamAddon.WEAK_NECK);
            // A freed target's void is its own.
            if (living == event.getTarget()) {
                continue;
            }
            if (!(living instanceof StandEntity)) {
                CreamEntity holder = CreamEntity.voidHolder(living);
                if (holder != null && holder.isInVoidState()) {
                    holder.endVoidByNullification();
                    event.protectLanding(living);
                }
            }
            living.removeEffect(CreamAddon.VOIDED);
            living.removeEffect(CreamAddon.INSIDE_CREAM);
            living.removeEffect(CreamAddon.TRUE_BLINDNESS);
        }
    }
}
