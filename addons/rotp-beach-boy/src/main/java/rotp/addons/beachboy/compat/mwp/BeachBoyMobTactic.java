package rotp.addons.beachboy.compat.mwp;

import net.minecraft.server.level.ServerLevel;
import rotp.addons.beachboy.util.BeachBoyCasts;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

final class BeachBoyMobTactic implements MobStandTactic {
    private static final String COOLDOWN = "rotp_mwp:beach_boy_cast";
    private static final String REEL_THINKS = "rotp_mwp:beach_boy_reels";

    @Override
    public boolean think(MobStandTacticContext context) {
        var mob = context.mob();
        var target = context.target();
        if (!context.inCombat() || target == null || !(mob.level() instanceof ServerLevel level)) {
            return false;
        }
        var data = mob.getPersistentData();
        var hook = BeachBoyCasts.active(mob);
        if (hook != null) {
            if (hook.getHookedEntity() != target) {
                hook.discard();
                return true;
            }
            boolean reeled = BeachBoyCasts.reel(hook);
            int thinks = data.getInt(REEL_THINKS) + 1;
            data.putInt(REEL_THINKS, thinks);
            return (thinks >= 3 && BeachBoyCasts.crush(hook)) || reeled;
        }
        if (level.getGameTime() < data.getLong(COOLDOWN) || BeachBoyCasts.cast(mob, target) == null) {
            return false;
        }
        data.putLong(COOLDOWN, level.getGameTime() + 25 * 20);
        data.putInt(REEL_THINKS, 0);
        return true;
    }
}
