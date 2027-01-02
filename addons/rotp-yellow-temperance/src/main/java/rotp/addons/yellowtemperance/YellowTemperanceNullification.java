package rotp.addons.yellowtemperance;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import rotp.addons.yellowtemperance.disguise.YellowTemperanceDisguiseState;
import rotp.addons.yellowtemperance.effect.ErosionService;
import rotp.addons.yellowtemperance.entity.YellowTemperanceControllerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Yellow Temperance's rows of the Disabler table, on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>YT1: the erosion of a creature in range that another user's punch or absorption put on it, or that keeps no user.
 * The creature carries the state, so the range is its own; it may be the caster. The caster's own erosions stay.</li>
 * <li>YT2: the disguises, the fake Stand beside, the doll and the Protection of another user in range, from his own
 * state; a Stand out takes the Protection up again on its next tick.</li>
 * </ul>
 */
@EventBusSubscriber(modid = YellowTemperanceAddon.MOD_ID)
public final class YellowTemperanceNullification {
    private YellowTemperanceNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity eroded : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && event.isInRange(living) && (living == event.getCaster()
                        || living == event.getTarget() || !event.isCaster(living))
                        && living.hasEffect(YellowTemperanceAddon.EROSION))) {
            var owner = StandStatusOrigins.keepProtected(eroded, YellowTemperanceAddon.EROSION, event::isProtectedOwner);
            if (owner != null) eroded.getPersistentData().putUUID(ErosionService.CASTER_KEY, owner);
            else if (!event.isCaster(ErosionService.casterId(eroded))) ErosionService.remove(eroded);
        }
        for (LivingEntity user : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && event.isInRange(living) && !event.isCastersOwn(living)
                        && !YellowTemperanceDisguiseState.of(living).isEmpty())) {
            YellowTemperanceControllerEntity controller = YellowTemperanceAddon.controller(user);
            if (controller != null) {
                controller.clearDisguise();
            }
            YellowTemperanceDisguiseState.end(user);
        }
    }
}
