package rotp.addons.thelock;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.thelock.state.LockState;
import rotp.addons.thelock.state.LockStateService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * The Lock's row of the Disabler table (R773).
 * <ul>
 * <li>TL1: the lock of another user on a creature in range ends by the lock's own clear (its state, the Lock effect on the
 * creature and on its Stand, and the resync to the clients). A lock the caster set stays, and so does one out of range:
 * the creature that carries the lock is the thing in range, not the user who set it.</li>
 * </ul>
 */
@EventBusSubscriber(modid = TheLockAddon.MOD_ID)
public final class TheLockNullification {
    private TheLockNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                candidate -> lockedByAnother(candidate, event))) {
            LockStateService.clear(target);
        }
    }

    private static boolean lockedByAnother(LivingEntity candidate, StandNullificationEvent event) {
        LockState state = candidate.getExistingDataOrNull(TheLockAddon.LOCK_STATE);
        return state != null && state.active() && !event.isCaster(state.ownerUuid());
    }
}
