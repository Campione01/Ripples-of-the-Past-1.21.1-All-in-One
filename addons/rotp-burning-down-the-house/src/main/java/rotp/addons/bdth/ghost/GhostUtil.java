package rotp.addons.bdth.ghost;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.bdth.BdthAddon;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;

public final class GhostUtil {
    private GhostUtil() {}

    public static boolean isBurningDownTheHouseUser(LivingEntity entity) {
        StandPower power = StandPower.get(entity);
        return power != null && power.hasPower() && power.getPowerType() == BdthAddon.BURNING_DOWN_THE_HOUSE.get();
    }

    public static boolean canTouchGhosts(LivingEntity entity) {
        return entity instanceof Player player && StandUtil.entityCanSeeStands(player);
    }

    public static boolean isInGhostRoom(Entity entity) {
        return entity.level().dimension() == BdthAddon.GHOST_ROOM;
    }
}
