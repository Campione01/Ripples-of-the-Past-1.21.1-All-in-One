package rotp.addons.scr;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.scr.service.RequiemSoulService;
import rotp.addons.scr.state.RequiemSoulState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Silver Chariot Requiem's rows of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>SC1: the soul state of a creature in range that another user's Stand put it in (the slumber, or the exchange with
 * its soul link) ends by the soul link's own clear, and an exchanged pair swaps its bodies back first: its places and
 * its health, as the exchange swapped them. A state that keeps the caster as its source stays, and so does the caster
 * himself.</li>
 * <li>SC2: the Chariot Virus goes from the creatures in range but the caster. The Stand the virus gives a player once
 * it is over is not given: it is the ending of the virus, not the survival of it.</li>
 * </ul>
 * Dark Aura is a held action, which the nine-second block refuses.
 */
@EventBusSubscriber(modid = SilverChariotRequiemAddon.MOD_ID)
public final class RequiemNullification {
    private static boolean removingVirus;

    private RequiemNullification() {}

    /** Whether the virus effect is being taken off by a nullification, which gives no Stand. */
    static boolean removingVirus() {
        return removingVirus;
    }

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        LivingEntity caster = event.getCaster();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                target -> (target == event.getTarget() || target != caster)
                        && !(target instanceof StandEntity) && target.isAlive())) {
            if (target.hasData(SilverChariotRequiemAddon.SOUL_STATE)) {
                RequiemSoulState state = SilverChariotRequiemAddon.soulState(target);
                if (state.isActive() && !event.isCaster(state.sourceOwnerId())) {
                    RequiemSoulService.clearByNullification(target, caster, level);
                }
            }
            if (target.hasEffect(SilverChariotRequiemAddon.CHARIOT_VIRUS_EFFECT)) {
                removingVirus = true;
                try {
                    target.removeEffect(SilverChariotRequiemAddon.CHARIOT_VIRUS_EFFECT);
                }
                finally {
                    removingVirus = false;
                }
            }
        }
    }
}
