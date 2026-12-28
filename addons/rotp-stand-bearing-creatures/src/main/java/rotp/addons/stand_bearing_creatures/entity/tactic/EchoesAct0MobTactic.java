package rotp.addons.stand_bearing_creatures.entity.tactic;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

/**
 * Echoes ACT0 on a creature (Koichi's egg hatches when its user needs it): the egg's own rule, which the add-on runs for
 * players only (EchoesAct0Awakening), at each think in combat: a chance by the user's health and the enemies within 10
 * blocks, 5 % more per miss up to 50 %, and a hatch at the latest ten minutes after the first think. The hatch replaces
 * ACT0 with ACT1 and raises Resolve to 1. Hatching is the egg's own life after its awakening, not an awakening of ACT1.
 */
public final class EchoesAct0MobTactic implements MobStandTactic {
    static final String SINCE = "rotp_mwp:echoes_act0_since";
    static final String FAILS = "rotp_mwp:echoes_act0_fails";
    public static final long GUARANTEE_TICKS = 10L * 60L * 20L;
    private static final double DETECTION_RANGE = 10.0D;
    private static final float FAIL_BONUS_PER_FAIL = 0.05F;
    private static final float FAIL_BONUS_MAX = 0.50F;

    private final ResourceLocation egg;
    private final ResourceLocation hatched;

    public EchoesAct0MobTactic(ResourceLocation egg, ResourceLocation hatched) {
        this.egg = egg;
        this.hatched = hatched;
    }

    @Override
    public boolean think(MobStandTacticContext context) {
        if (!context.inCombat()) {
            return false;
        }
        Mob mob = context.mob();
        StandPower power = context.power();
        if (power.getPowerType() == null || !egg.equals(power.getPowerType().getId())) {
            return false;
        }
        CompoundTag data = mob.getPersistentData();
        long now = mob.level().getGameTime();
        if (!data.contains(SINCE)) {
            data.putLong(SINCE, now);
        }
        boolean hatch;
        if (now - data.getLong(SINCE) >= GUARANTEE_TICKS) {
            hatch = true;
        }
        else {
            float base = chance(mob.getHealth(), mob.getHealth() >= mob.getMaxHealth(), enemiesNear(mob, context.target()));
            int fails = data.getInt(FAILS);
            hatch = base > 0.0F
                    && mob.getRandom().nextFloat() < Math.min(base + Math.min(fails * FAIL_BONUS_PER_FAIL, FAIL_BONUS_MAX),
                            1.0F);
            if (!hatch && base > 0.0F) {
                data.putInt(FAILS, fails + 1);
            }
        }
        return hatch && hatch(mob, power);
    }

    private boolean hatch(Mob mob, StandPower power) {
        StandType next = MobPowerUtil.findStand(hatched.toString());
        if (next == null || !MobPowerUtil.allowsStand(mob, hatched) || !(mob.level() instanceof ServerLevel level)
                || !StandPowerTransitions.replace(power, egg, new StandInstance(next)).applied()) {
            return false;
        }
        if (power.getResolveLevel() < 1) {
            power.setResolveLevel(1);
        }
        mob.getPersistentData().remove(SINCE);
        mob.getPersistentData().remove(FAILS);
        StandEntity stand = StandPowerMobGoal.summonTacticStand(mob, power) ? power.getSummonedStandEntity() : null;
        LivingEntity hatch = stand != null ? stand : mob;
        level.sendParticles(ParticleTypes.FLASH, hatch.getX(), hatch.getY(0.5D), hatch.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, hatch.getX(), hatch.getY(0.5D), hatch.getZ(),
                24, 0.4D, 0.5D, 0.4D, 0.06D);
        level.playSound(null, hatch.getX(), hatch.getY(), hatch.getZ(), SoundEvents.TURTLE_EGG_CRACK,
                mob.getSoundSource(), 1.0F, 1.0F);
        return true;
    }

    /** Players (not in creative or spectator) and creatures after this one within 10 blocks; one box query. */
    static int enemiesNear(Mob mob, LivingEntity target) {
        return mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(DETECTION_RANGE),
                entity -> entity != mob && entity.isAlive()
                        && (entity == target
                                || entity instanceof Player player && !player.isCreative() && !player.isSpectator()
                                || entity instanceof Mob other && other.getTarget() == mob)).size();
    }

    // EchoesAct0Awakening.chance, copied: mwp does not depend on the add-on
    static float chance(float health, boolean fullHealth, int enemyCount) {
        int hp = Mth.ceil(health);
        boolean fewEnemies = enemyCount >= 1 && enemyCount <= 3;
        boolean manyEnemies = enemyCount >= 4;
        if (hp >= 1 && hp <= 3) {
            if (fewEnemies) {
                return splitChance(0.45F, 3, hp, 1, 3);
            }
            return manyEnemies ? splitChance(0.55F, 3, hp, 1, 3) : 0.0F;
        }
        if (hp >= 4 && hp <= 10) {
            if (fewEnemies) {
                return splitChance(0.20F, 7, hp, 4, 10);
            }
            return manyEnemies ? splitChance(0.30F, 7, hp, 4, 10) : 0.0F;
        }
        if (hp >= 11 && hp <= 20) {
            if (fullHealth && manyEnemies) {
                return splitChance(0.40F, 10, hp, 11, 20);
            }
            return fewEnemies ? splitChance(0.05F, 10, hp, 11, 20) : 0.0F;
        }
        return 0.0F;
    }

    private static float splitChance(float totalChance, int totalParts, int hp, int minHp, int maxHp) {
        if (hp < minHp || hp > maxHp) {
            return 0.0F;
        }
        int parts = Mth.clamp(maxHp - hp + 1, 1, totalParts);
        return totalChance * parts / totalParts;
    }
}
