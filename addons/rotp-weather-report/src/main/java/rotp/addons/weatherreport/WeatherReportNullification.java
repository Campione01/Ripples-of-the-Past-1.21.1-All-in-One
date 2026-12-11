package rotp.addons.weatherreport;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.weatherreport.entity.WeatherReportFugaSummonerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Weather Report's rows of the Disabler table (R773).
 * <ul>
 * <li>WR1: the Fuga storm of another user in range ends. Its own removal marks it terminal in FuguStormTerminalData,
 * discards the fish, pufferfish and clouds it tracks wherever they are, and tells its Stand; a dependent that is not
 * loaded then ends by the same mark when it next ticks. The fish themselves are the core's projectiles.</li>
 * <li>WR2: Cloud Shield ends on the creatures in range that are not players (the core's clear takes the players').
 * The icicle is the core's projectile.</li>
 * </ul>
 */
@EventBusSubscriber(modid = WeatherReportAddon.MOD_ID)
public final class WeatherReportNullification {
    private WeatherReportNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (WeatherReportFugaSummonerEntity storm : level.getEntitiesOfClass(WeatherReportFugaSummonerEntity.class,
                event.getRegion(), storm -> storm.isAlive() && !event.isCaster(storm.getOwnerUuid()))) {
            storm.discard();
        }
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && !(living instanceof Player) && !event.isCastersOwn(living))) {
            creature.removeEffect(WeatherReportAddon.CLOUD_SHIELD_EFFECT);
        }
    }
}
