package rotp.addons.ger;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.ger.state.GerLivingState;
import rotp.addons.ger.state.GerRtzRewindService;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Gold Experience Requiem's rows of the Disabler table (R773), on the core's Stand nullification that a Disabler posts:
 * what another user's Requiem keeps up in the box ends, the caster's own stays.
 * <ul>
 * <li>GR2, time: another user's Return to Zero mark whose region meets the box ends; he keeps the ability.</li>
 * <li>GR1: another Requiem's Disabler block on a creature in range ends; the press then holds the box itself.</li>
 * <li>GR3: another user's death loop lets its victim go, standing if the victim was in a loop death.</li>
 * <li>GR4: the lockdowns other users' Return to Zero left on creatures in range end, on the caster too.</li>
 * <li>GR5 is the core's (the lifeforms), GR6 only visuals.</li>
 * </ul>
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID)
public final class GerNullification {
    private GerNullification() {}

    @SubscribeEvent
    public static void onTime(StandNullificationEvent.Time event) {
        GerRtzRewindService.dropMarksMeeting(
                event.getLevel(), event.getRegion(), event.getCaster().getUUID());
    }

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        for (LivingEntity living : event.getLevel().getEntitiesOfClass(
                LivingEntity.class, event.getRegion())) {
            if (!living.hasData(GoldExperienceRequiemAddon.LIVING_STATE)) {
                continue;
            }
            GerLivingState state = GoldExperienceRequiemAddon.livingState(living);
            if (state.disablerActive() && !event.isCaster(state.disablerCaster())) {
                state.clearDisabler();
            }
            if (state.undieActive() && !event.isCaster(state.undieCaster())) {
                GoldExperienceRequiemGameEvents.leaveUndieLoop(living, state);
            }
            state.clearReturnToZeroDisablesExcept(event.getCaster().getUUID());
        }
    }
}
