package rotp.addons.planetwaves;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.planetwaves.ability.MeteorAttractionAbility;
import rotp.addons.planetwaves.entity.MeteoriteEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Planet Waves' row of the Disabler table (R773).
 * <ul>
 * <li>PW1: the meteors of another user in range are discarded, and with them the rest of their shower: the meteors
 * still due, and those of a shower whose maker stands in range. A meteor whose Stand is gone is an orphan nobody can
 * have called but another user, and goes too.</li>
 * <li>PW2: the grab is a held action, which the nine-second block refuses.</li>
 * </ul>
 */
@EventBusSubscriber(modid = PlanetWavesAddon.MOD_ID)
public final class PlanetWavesNullification {
    private PlanetWavesNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        Set<UUID> endedShowers = new HashSet<>();
        for (MeteoriteEntity meteor : level.getEntitiesOfClass(
                MeteoriteEntity.class,
                event.getRegion(),
                meteor -> meteor.isAlive()
                        && !event.isCastersOwn(meteor.resolveController()))) {
            StandEntity controller = meteor.resolveController();
            if (controller != null) {
                endedShowers.add(controller.getUUID());
            }
            meteor.discard();
        }
        MeteorAttractionAbility.endDueShowers((stand, user) ->
                !event.isCastersOwn(stand)
                        && !event.isCastersOwn(user)
                        && (endedShowers.contains(stand.getUUID())
                                || event.isInRange(stand)
                                || event.isInRange(user)));
    }
}
