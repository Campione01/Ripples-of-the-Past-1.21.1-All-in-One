package rotp.addons.wired;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.core.api.creature.MobStandAI;

/** MWP calls this entry point for both combat picks and idle support. */
final class WiredMobTactic implements MobStandTactic {
    static void register() {
        MobStandTactics.register(WiredAddon.id("wired"), new WiredMobTactic());
    }

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        if (!(mob.level() instanceof ServerLevel level) || MobStandAI.think(mob) != MobStandAI.Think.PRESS) {
            return false;
        }
        LivingEntity target = MobStandAI.target(mob);
        WiredMob.act(level, mob, context.power(), target == null ? context.target() : target);
        // The generic player-input picker has no knowledge of friendly cables or a carried dish.
        return true;
    }
}
