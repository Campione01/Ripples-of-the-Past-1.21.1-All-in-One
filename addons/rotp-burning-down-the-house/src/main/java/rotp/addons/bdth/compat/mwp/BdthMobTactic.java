package rotp.addons.bdth.compat.mwp;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import rotp.addons.bdth.room.GhostCreatureVisits;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

final class BdthMobTactic implements MobStandTactic {
    private static final String COOLDOWN = "rotp_mwp:bdth_next_visit";

    @Override
    public boolean think(MobStandTacticContext context) {
        var mob = context.mob();
        if (!context.inCombat() || context.target() == null || !(mob.level() instanceof ServerLevel level) || !isHurt(mob)) {
            return false;
        }
        if (level.getGameTime() < mob.getPersistentData().getLong(COOLDOWN)) {
            return false;
        }
        return GhostCreatureVisits.enter(mob, context.target(), () -> isHurt(mob),
                hidden -> hidden.getPersistentData().putLong(COOLDOWN, level.getGameTime() + 60 * 20));
    }

    private static boolean isHurt(Mob mob) {
        return mob.getHealth() < mob.getMaxHealth() * 0.5F;
    }
}
