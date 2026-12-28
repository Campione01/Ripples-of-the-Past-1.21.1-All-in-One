package rotp.addons.stand_bearing_creatures.util;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import rotp.core.powersystem.standpower.StandPower;

public final class OwnedStand {
    private OwnedStand() {}

    @Nullable
    public static Component nameFor(UUID viewer, Entity target) {
        if (!(target instanceof LivingEntity living) || !(target instanceof OwnableEntity pet)
                || !viewer.equals(pet.getOwnerUUID())) return null;
        StandPower power = StandPower.get(living);
        return power == null ? null : power.getStandInstance().map(stand -> stand.getStandName(false)).orElse(null);
    }
}
