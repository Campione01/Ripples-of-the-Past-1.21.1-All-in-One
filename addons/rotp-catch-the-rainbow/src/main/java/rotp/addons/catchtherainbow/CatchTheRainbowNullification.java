package rotp.addons.catchtherainbow;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.catchtherainbow.effect.RainRedemptionEffect;
import rotp.addons.catchtherainbow.entity.CatchTheRainbowEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Catch the Rainbow's row of the Disabler table (R773): CT2, the Rain Merge and the Rain Redemption of every other user
 * in range end. Rain Merge ends as its own toggle ends it: the Stand's flag off, then the effect. Rain Redemption ends
 * without the death its removal gives (owner, 2026-11-18): it has to end here, before the core's clear of the players'
 * effects, which would remove it plainly and kill its user.
 */
@EventBusSubscriber(modid = CatchTheRainbowAddon.MOD_ID)
public final class CatchTheRainbowNullification {
    private CatchTheRainbowNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity user : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && !(living instanceof StandEntity) && !event.isCastersOwn(living))) {
            endMerge(user);
            if (user.hasEffect(CatchTheRainbowAddon.RAIN_REDEMPTION_EFFECT)) {
                RainRedemptionEffect.endWithoutKill(user);
            }
        }
    }

    // a recalled Stand keeps the merge on, and it is the user who stands in range
    private static void endMerge(LivingEntity user) {
        CatchTheRainbowEntity stand = CatchTheRainbowAddon.controller(user);
        if (stand == null) {
            stand = CatchTheRainbowEntity.recalled(user);
        }
        if (stand != null) {
            stand.setMergeActive(false);
        }
        user.removeEffect(CatchTheRainbowAddon.RAIN_MERGE_EFFECT);
    }
}
