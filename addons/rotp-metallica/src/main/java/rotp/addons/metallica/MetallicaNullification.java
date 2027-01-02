package rotp.addons.metallica;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.metallica.state.MetallicaInvisibilityState.ClearReason;
import rotp.addons.metallica.state.MetallicaIronState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Metallica's rows of the Disabler table (R773): MT1, the lack of iron that another user put on a creature in range, the
 * caster too (the state and the effect both go); MT2, the invisibility of every other user in range, ended as its
 * user's own toggle ends it.
 */
@EventBusSubscriber(modid = MetallicaAddon.MOD_ID)
public final class MetallicaNullification {
    private MetallicaNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && event.isInRange(living) && (living == event.getCaster()
                        || living == event.getTarget() || !event.isCastersOwn(living)))) {
            endLackOfIron(event, living);
            // The invisibility of the caster and of a freed target is their own.
            if (!event.isCastersOwn(living) && living.hasData(MetallicaAddon.INVISIBILITY_STATE)
                    && MetallicaAddon.invisibility(living).active()) {
                MetallicaAddon.invisibility(living).clear(living, ClearReason.NULLIFIED);
            }
        }
    }

    private static void endLackOfIron(StandNullificationEvent event, LivingEntity target) {
        if (target.hasData(MetallicaAddon.IRON_STATE)) {
            MetallicaIronState state = MetallicaAddon.ironState(target);
            if (event.isCaster(state.sourceOwner().orElse(null))) {
                return;
            }
            state.clear(target);
        }
        target.removeEffect(MetallicaAddon.LACK_OF_IRON);
    }
}
