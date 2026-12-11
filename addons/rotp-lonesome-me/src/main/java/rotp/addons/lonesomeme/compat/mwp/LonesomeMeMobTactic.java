package rotp.addons.lonesomeme.compat.mwp;

import net.minecraft.server.level.ServerLevel;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeBindEffect;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

final class LonesomeMeMobTactic implements MobStandTactic {
    private static final String COOLDOWN = "rotp_mwp:lonesomeme_cast";
    private static final String PULL_THINKS = "rotp_mwp:lonesomeme_pulls";

    @Override
    public boolean think(MobStandTacticContext context) {
        var mob = context.mob();
        var target = context.target();
        if (!context.inCombat() || target == null || !(mob.level() instanceof ServerLevel level)
                || BodyTravelEffect.isTravelling(mob)) {
            return false;
        }
        var data = mob.getPersistentData();
        var rope = LonesomeRopeEntity.getRopeOf(mob);
        if (rope != null) {
            if (rope.getEntityAttachedTo() != target || !RopeBindEffect.isBoundTo(target, rope)) {
                return false;
            }
            boolean moved = rope.pullCreatureTarget();
            int thinks = data.getInt(PULL_THINKS) + 1;
            data.putInt(PULL_THINKS, thinks);
            return (thinks >= 3 && rope.startReeling()) || moved;
        }
        double distance = mob.distanceToSqr(target);
        if (distance < 36.0D || distance > 144.0D || level.getGameTime() < data.getLong(COOLDOWN)
                || !LonesomeMeAddon.performForCreature(mob, LonesomeMeAddon.Move.BIND_TARGET)) {
            return false;
        }
        data.putInt(PULL_THINKS, 0);
        data.putLong(COOLDOWN, level.getGameTime() + 20 * 20);
        return true;
    }
}
