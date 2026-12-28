package rotp.addons.spicegirl;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.spicegirl.state.ElasticTargetState;
import rotp.addons.spicegirl.state.SpiceGirlElasticService;
import rotp.addons.spicegirl.state.SpiceGirlSoftAreaService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Spice Girl's rows of the Disabler table (R773): SG1, the elasticity of creatures another user made elastic; SG2, the
 * softened blocks of other owners. Kept out of SpiceGirlModEvents, which carries no @SubscribeEvent.
 */
@EventBusSubscriber(modid = SpiceGirlAddon.MOD_ID)
public final class SpiceGirlNullification {
    private SpiceGirlNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                target -> target.hasData(SpiceGirlAddon.ELASTIC_TARGET) && elasticByAnother(event, target))) {
            // the bounce let the creature fall unhurt; it loses that protection with the elasticity
            if (!event.sparesHelp() && SpiceGirlElasticService.clearTarget(target)) {
                event.protectLanding(target);
            }
        }
        SpiceGirlSoftAreaService.removeAreasOfOthers(level, event.getRegion(), event::isCaster);
    }

    private static boolean elasticByAnother(StandNullificationEvent event, LivingEntity target) {
        ElasticTargetState state = SpiceGirlAddon.targetState(target);
        return state.isActive() && !event.isCaster(state.ownerUuid());
    }
}
