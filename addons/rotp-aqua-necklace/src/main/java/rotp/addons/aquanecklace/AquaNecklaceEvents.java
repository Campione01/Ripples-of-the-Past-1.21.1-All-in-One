package rotp.addons.aquanecklace;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import rotp.addons.aquanecklace.entity.AquaNecklaceEntity;

public final class AquaNecklaceEvents {
    private AquaNecklaceEvents() {}

    public static void finishDrinking(LivingEntityUseItemEvent.Finish event) {
        AquaNecklaceEntity.releaseCreatureHostAfterDrinking(event.getEntity(), event.getItem());
    }

    public static void registerAttributes(
            EntityAttributeCreationEvent event) {
        event.put(
                AquaNecklaceAddon.AQUA_NECKLACE_ENTITY.get(),
                StandEntity.createAttributes().build());
    }
}
