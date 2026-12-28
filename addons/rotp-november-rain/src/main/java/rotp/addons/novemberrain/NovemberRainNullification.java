package rotp.addons.novemberrain;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandSlots;

import rotp.addons.novemberrain.entity.RainDropEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * November Rain's row of the Disabler table (R773): NR1. The rain drops of another user in range are discarded (a vanilla
 * throwable, not on the core's projectile base), and Cut Eyelid ends on the creatures in range but the caster's own.
 */
@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID)
public final class NovemberRainNullification {
    private NovemberRainNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (NovemberRainStandEntity stand : level.getEntitiesOfClass(NovemberRainStandEntity.class, event.getRegion(),
                s -> event.isInRange(s) && !event.isCastersOwn(s))) {
            if (stand.getUser() != null && stand.getUserPower() != null) {
                NovemberRainAddon.NOVEMBER_RAIN.get().forceUnsummon(stand.getUser(), stand.getUserPower());
            }
        }
        for (RainDropEntity drop : level.getEntitiesOfClass(RainDropEntity.class, event.getRegion(),
                drop -> drop.isAlive() && !event.isCastersOwn(drop))) {
            drop.discard();
        }
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && (!event.isCastersOwn(living)
                        || living == event.getTarget() && !isNovemberRainUser(living)))) {
            creature.removeEffect(NovemberRainAddon.CUT_EYELID);
        }
    }

    // The effect keeps no owner, and Precision Drop on a block can cut its own user standing below it.
    private static boolean isNovemberRainUser(LivingEntity living) {
        return StandSlots.powers(living).stream()
                .anyMatch(power -> power.getPowerType() == NovemberRainAddon.NOVEMBER_RAIN.get());
    }
}
