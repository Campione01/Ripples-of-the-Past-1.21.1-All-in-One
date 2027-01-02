package rotp.addons.survivor.event;

import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.survivor.SurvivorAddon;
import rotp.addons.survivor.util.AngerHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Survivor's row of the Disabler table, on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>SV1: Survivor's anger in range ends, releasing the target and speed modifier of an affected mob's forced hunt.
 * The caster is freed too, unless Survivor is their own Stand. A hunt sustained by the caster stays.</li>
 * </ul>
 * The wetness that grows the anger is the creature's own and stays.
 */
@EventBusSubscriber(modid = SurvivorAddon.MOD_ID)
public final class SurvivorNullification {
    private SurvivorNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        Iterable<LivingEntity> candidates = event.isContact() ? event.getContactBodies()
                : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion());
        for (LivingEntity creature : candidates) {
            UUID owner = MobAggroHandler.huntOwner(creature);
            if (creature.isAlive() && event.isInRange(creature)
                    && (StandNullificationEvent.standUserOf(creature) != event.getCaster()
                            // Anger keeps no owner. On whoever nullifies it is their own only if Survivor is their Stand.
                            || (creature == event.getCaster() || creature == event.getTarget())
                                    && !SurvivorAddon.isSurvivorUser(creature))
                    && !event.isCaster(owner) && (owner != null || hasAnger(creature))) {
                AngerHelper.resetAnger(creature);
                MobAggroHandler.forget(creature);
            }
        }
    }

    private static boolean hasAnger(LivingEntity creature) {
        CompoundTag data = creature.getPersistentData();
        return AngerHelper.getAnger(creature) > 0
                || data.contains(AngerHelper.ANGER_TIMER)
                || data.contains(AngerHelper.WARMUP_TIMER);
    }
}
