package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.core.init.ModParticles;
import rotp.core.powersystem.standpower.StandPower;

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
    private static final float STAMINA_COST = 140.0F;
    private static final double SERVE_RANGE = 6.0D;
    private static final int MAX_GUESTS = 3;
    private static final int MEAL_DISPLAY_TICKS = 20;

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
                other -> other != mob && other.getType() == mob.getType() && needsMeal(other));
        if (!StandPowerMobGoal.beginTactic(mob, context.power(), STAMINA_COST,
                () -> needsMeal(mob) || guests.stream().anyMatch(guest -> canServe(mob, guest)))) {
            return false;
        }
        if (needsMeal(mob)) {
            serve(mob);
        }
        int served = 0;
        for (Mob guest : guests) {
            if (canServe(mob, guest)) {
                serve(guest);
                if (++served == MAX_GUESTS) {
                    break;
                }
            }
        }
        TacticCooldowns.start(mob, COOLDOWN, COOLDOWN_TICKS);
        return false;
    }

    /** Give the idle Stand time to appear and serve before the goal starts retracting it. */
    public static boolean showingMeal(Mob mob, StandPower power) {
        return mob.isAlive() && power.getPowerType() != null
                && MobStandAdapters.PEARL_JAM.equals(power.getPowerType().getId())
                && mob.level().getGameTime() < mob.getPersistentData().getLong(COOLDOWN)
                        - COOLDOWN_TICKS + MEAL_DISPLAY_TICKS;
    }

    private static boolean needsMeal(Mob eater) {
        return eater.isAlive() && eater.getHealth() < eater.getMaxHealth();
    }

    private static boolean canServe(Mob chef, Mob guest) {
        return needsMeal(guest) && StandPowerMobGoal.canReachTacticTarget(chef, guest, SERVE_RANGE);
    }

    private static void serve(Mob eater) {
        eater.heal(HEAL);
        mealEffects(eater);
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
