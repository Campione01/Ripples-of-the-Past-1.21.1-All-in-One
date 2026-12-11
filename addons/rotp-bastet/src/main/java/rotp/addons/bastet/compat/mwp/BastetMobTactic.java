package rotp.addons.bastet.compat.mwp;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bastet.block.BastetOutletBlock;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

final class BastetMobTactic implements MobStandTactic {
    private static final String COOLDOWN = "rotp_mwp:bastet_next_outlet";

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        var target = context.target();
        if (!context.inCombat() || target == null || !(mob.level() instanceof ServerLevel level)) {
            return false;
        }
        var data = mob.getPersistentData();
        if (level.getGameTime() < data.getLong(COOLDOWN) || !BastetOutletBlock.placeOutlet(level, mob, target)) {
            return false;
        }
        data.putLong(COOLDOWN, level.getGameTime() + 20 * 20);
        Vec3 away = mob.position().subtract(target.position()).multiply(1.0D, 0.0D, 1.0D).normalize();
        mob.setDeltaMovement(away.x * 0.38D, mob.getDeltaMovement().y, away.z * 0.38D);
        return true;
    }
}
