package rotp.addons.khnum;

import java.util.LinkedHashSet;
import java.util.Set;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.khnum.disguise.DisguiseRetaliationService;
import rotp.addons.khnum.disguise.DisguiseScaleService;
import rotp.addons.khnum.disguise.KhnumDisguiseState;
import rotp.addons.khnum.entity.KhnumControllerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Khnum's row of the Disabler table, on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>KH1: every other user in range loses his disguise and the size it gave him, and his controller goes: the user is
 * the thing that carries the state, so the range is his, and the controller stands where he does.</li>
 * </ul>
 */
@EventBusSubscriber(modid = KhnumAddon.MOD_ID)
public final class KhnumNullification {
    private KhnumNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        Set<LivingEntity> users = new LinkedHashSet<>(level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && !event.isCastersOwn(living)
                        && living.hasData(KhnumAddon.DISGUISE_STATE)));
        for (KhnumControllerEntity controller : level.getEntitiesOfClass(KhnumControllerEntity.class,
                event.getRegion(), stand -> stand.isAlive() && !event.isCastersOwn(stand))) {
            LivingEntity user = controller.getUser();
            if (user != null) {
                users.add(user);
            }
            else {
                controller.discard();
            }
        }
        for (LivingEntity user : users) {
            end(user);
        }
    }

    private static void end(LivingEntity user) {
        KhnumControllerEntity controller = KhnumAddon.controller(user);
        if (controller != null) {
            controller.clearForLifecycle();
        }
        KhnumDisguiseState.clear(user);
        DisguiseScaleService.reset(user);
        if (user instanceof Player player) {
            DisguiseRetaliationService.clear(player);
        }
        if (controller != null) {
            StandPower power = StandPower.get(user);
            if (power != null && power.getSummonedStandEntity() == controller) {
                power.getPowerType().forceUnsummon(user, power);
            }
            controller.discard();
        }
    }
}
