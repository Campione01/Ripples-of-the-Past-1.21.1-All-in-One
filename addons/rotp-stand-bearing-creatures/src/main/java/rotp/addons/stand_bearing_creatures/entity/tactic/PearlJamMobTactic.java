package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.core.init.ModParticles;

/**
 * Pearl Jam on a creature (Tonio, a cook whose food heals): a support Stand that never attacks. Out of combat at every
 * think, in combat at every third, it heals its user and up to 3 hurt creatures of the user's own kind within 6 blocks
 * (4 health each), at most once every 15 seconds. It never claims a think. The add-on's food moves need a player.
 */
public final class PearlJamMobTactic implements MobStandTactic {
    static final String COOLDOWN = "rotp_mwp:pearl_jam_meal";
    static final String COMBAT_THINKS = "rotp_mwp:pearl_jam_thinks";
    static final int COOLDOWN_TICKS = 15 * 20;
    static final float HEAL = 4.0F;
    private static final double SERVE_RANGE = 6.0D;
    private static final int MAX_GUESTS = 3;

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        if (context.inCombat()) {
            int thinks = mob.getPersistentData().getInt(COMBAT_THINKS) + 1;
            mob.getPersistentData().putInt(COMBAT_THINKS, thinks % 3);
            if (thinks % 3 != 0) {
                return false;
            }
        }
        if (!TacticCooldowns.ready(mob, COOLDOWN)) {
            return false;
        }
        List<Mob> guests = mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(SERVE_RANGE),
                other -> other != mob && other.getType() == mob.getType() && other.isAlive()
                        && other.getHealth() < other.getMaxHealth());
        boolean served = serve(mob);
        for (int index = 0; index < guests.size() && index < MAX_GUESTS; index++) {
            served |= serve(guests.get(index));
        }
        if (served) {
            TacticCooldowns.start(mob, COOLDOWN, COOLDOWN_TICKS);
        }
        return false;
    }

    private static boolean serve(Mob eater) {
        if (eater.getHealth() >= eater.getMaxHealth()) {
            return false;
        }
        eater.heal(HEAL);
        mealEffects(eater);
        return true;
    }

    static void mealEffects(LivingEntity eater) {
        if (eater.level() instanceof ServerLevel level) {
            // the Pearl Jam add-on's own meal sign (PearlJamFoodService.finishTreatmentEffects); hearts read as breeding
            level.sendParticles(ModParticles.HAMON_AURA_RED.get(), eater.getX(), eater.getY() + eater.getBbHeight() * 0.6D,
                    eater.getZ(), 12, 0.35D, 0.45D, 0.35D, 0.04D);
            level.playSound(null, eater.getX(), eater.getY(), eater.getZ(), SoundEvents.GENERIC_EAT,
                    eater.getSoundSource(), 0.5F, 0.9F + level.random.nextFloat() * 0.2F);
        }
    }
}
