package rotp.addons.stand_bearing_creatures.entity.tactic;

import net.minecraft.world.entity.LivingEntity;

/** A tactic's per-mob cooldowns, kept in the mob's own data (no map of mobs to leak). */
final class TacticCooldowns {
    private TacticCooldowns() {}

    static boolean ready(LivingEntity entity, String key) {
        return entity.level().getGameTime() >= entity.getPersistentData().getLong(key);
    }

    static void start(LivingEntity entity, String key, int ticks) {
        entity.getPersistentData().putLong(key, entity.level().getGameTime() + ticks);
    }
}
