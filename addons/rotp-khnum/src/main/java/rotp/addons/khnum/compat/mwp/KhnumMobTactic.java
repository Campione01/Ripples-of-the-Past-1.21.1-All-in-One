package rotp.addons.khnum.compat.mwp;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.khnum.disguise.KhnumDisguiseState;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

final class KhnumMobTactic implements MobStandTactic {
    private static final String COOLDOWN = "rotp_mwp:khnum_disguise";

    @Override
    public boolean think(MobStandTacticContext context) {
        var mob = context.mob();
        var target = context.target();
        if (!(mob.level() instanceof ServerLevel level)) {
            return false;
        }
        if (context.inCombat()) {
            // Keep the disguise until melee consumes it.
            return KhnumDisguiseState.of(mob).isDisguised();
        }
        if (target != null && target.isAlive() && mob.distanceToSqr(target) <= 16.0D * 16.0D) {
            return false;
        }
        var data = mob.getPersistentData();
        if (level.getGameTime() < data.getLong(COOLDOWN) || !KhnumDisguiseState.disguiseCreature(mob)) {
            return false;
        }
        data.putLong(COOLDOWN, level.getGameTime() + 40 * 20);
        return true;
    }

    // Khnum on a creature is its villager disguise; a body that cannot wear it would hold a Stand it never uses.
    @Override
    public boolean suits(LivingEntity creature) {
        return KhnumDisguiseState.passesAsVillager(creature);
    }
}
