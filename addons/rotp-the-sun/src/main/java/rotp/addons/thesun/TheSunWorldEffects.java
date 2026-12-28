package rotp.addons.thesun;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import rotp.addons.thesun.entity.TheSunEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.WorldEffects;
import rotp.core.impl.stands._entitybase.StandEntityUnsummonAction.StandUnsummonInstance;
import rotp.core.powersystem.standpower.StandPower;

final class TheSunWorldEffects {
    private TheSunWorldEffects() {}

    static List<WorldEffects.Effect> list(ServerLevel level) {
        List<WorldEffects.Effect> effects = new ArrayList<>();
        for (TheSunEntity sun : level.getEntities(TheSunAddon.THE_SUN_ENTITY.get(), TheSunWorldEffects::isActiveManifestation)) {
            LivingEntity owner = maintainedOwner(sun, level);
            if (owner == null) {
                continue;
            }
            effects.add(new WorldEffects.Effect(sun.getUUID().toString(), owner, WorldEffects.Type.OTHER,
                    Component.translatable("stand.rotp_nextalbum.the_sun"),
                    new WorldEffects.Magnitude(TheSunEntity.EFFECT_RADIUS, "blocks"),
                    null, by -> recall(sun), null));
        }
        return effects;
    }

    static void onNullification(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (AABB region : event.getRegions()) {
            for (TheSunEntity sun : level.getEntitiesOfClass(
                    TheSunEntity.class, region, TheSunWorldEffects::isActiveManifestation)) {
                LivingEntity owner = maintainedOwner(sun, level);
                if (owner != null && !event.isCaster(owner.getUUID()) && event.isInRange(sun)) {
                    recall(sun);
                }
            }
        }
    }

    private static LivingEntity maintainedOwner(TheSunEntity sun, ServerLevel level) {
        LivingEntity owner = sun.getUser();
        StandPower power = sun.getUserPower();
        return owner != null && owner.isAlive() && owner.level() == level && power != null
                && power.getSummonedStandEntity() == sun ? owner : null;
    }

    private static boolean isActiveManifestation(TheSunEntity sun) {
        return sun.isAlive() && sun.hasFixedTarget() && !(sun.getCurStandAction() instanceof StandUnsummonInstance);
    }

    private static boolean recall(TheSunEntity sun) {
        sun.onUnsummonUserInput();
        return sun.isRemoved() || sun.getCurStandAction() instanceof StandUnsummonInstance;
    }
}
