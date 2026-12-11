package rotp.addons.aquanecklace.compat.mwp;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import rotp.addons.aquanecklace.AquaNecklaceAddon;
import rotp.addons.aquanecklace.entity.AquaNecklaceEntity;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

final class AquaNecklaceMobTactic implements MobStandTactic {
    private static final String COOLDOWN = "rotp_mwp:aqua_necklace_reenter";

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        LivingEntity target = context.target();
        if (!context.inCombat() || target == null || !(mob.level() instanceof ServerLevel level)) {
            return false;
        }
        AquaNecklaceEntity stand = AquaNecklaceAddon.activeStand(mob);
        if (stand == null) {
            return false;
        }
        if (stand.isCreaturePossession()) {
            return keepDistance(mob, stand.getPossessedTarget());
        }
        var data = mob.getPersistentData();
        if (level.getGameTime() < data.getLong(COOLDOWN)
                || (!target.isInWaterOrRain() && mob.distanceToSqr(target) > 16.0D)
                || !stand.startCreaturePossession(target)) {
            return false;
        }
        data.putLong(COOLDOWN, level.getGameTime() + 30 * 20);
        keepDistance(mob, target);
        return true;
    }

    private static boolean keepDistance(Mob mob, LivingEntity host) {
        if (host == null || mob.distanceToSqr(host) >= 36.0D) {
            return false;
        }
        Vec3 away = mob.position().subtract(host.position()).multiply(1.0D, 0.0D, 1.0D).normalize();
        if (away.lengthSqr() < 1.0E-6D) {
            return false;
        }
        mob.setDeltaMovement(new Vec3(away.x * 0.38D, mob.getDeltaMovement().y, away.z * 0.38D));
        return true;
    }
}
