package rotp.addons.stand_bearing_creatures.entity.tactic;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;

/**
 * Justice on a creature (Enya's fog, which puppets anyone with a wound): in combat, a fog around the user (darkness and
 * slowness for 5 seconds to visible targets within 8 blocks); a target hurt in the last 5 seconds is puppeted once
 * per fog, with a pull toward the user. One fog every 20 seconds. The add-on's own moves act only for a player.
 */
public final class JusticeMobTactic implements MobStandTactic {
    static final String COOLDOWN = "rotp_mwp:justice_fog";
    static final int COOLDOWN_TICKS = 20 * 20;
    private static final float STAMINA_COST = 100.0F;
    private static final double FOG_RANGE = 8.0D;
    private static final int WOUND_TICKS = 100;

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        LivingEntity target = context.target();
        if (!context.inCombat() || target == null || !(mob.level() instanceof ServerLevel level)
                || !TacticCooldowns.ready(mob, COOLDOWN)
                || !StandPowerMobGoal.beginTactic(mob, context.power(), STAMINA_COST,
                        () -> StandPowerMobGoal.canReachTacticTarget(mob, target, FOG_RANGE))) {
            return false;
        }
        fog(mob, target);
        pullWoundedTarget(mob, target);
        for (Player player : level.getEntitiesOfClass(Player.class, mob.getBoundingBox().inflate(FOG_RANGE),
                player -> player != target && !player.isCreative() && !player.isSpectator())) {
            if (StandPowerMobGoal.canReachTacticTarget(mob, player, FOG_RANGE)) {
                fog(mob, player);
            }
        }
        level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY(0.5D), mob.getZ(),
                30, 1.5D, 0.5D, 1.5D, 0.025D);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                mob.getSoundSource(), 0.8F, 0.8F);
        TacticCooldowns.start(mob, COOLDOWN, COOLDOWN_TICKS);
        return true;
    }

    private static void pullWoundedTarget(Mob mob, LivingEntity target) {
        if (!wounded(target) || !StandPowerMobGoal.canReachTacticTarget(mob, target, FOG_RANGE)) {
            return;
        }
        Vec3 pull = mob.position().subtract(target.position());
        if (pull.lengthSqr() <= 1.0E-6D) {
            return;
        }
        Vec3 step = pull.normalize().scale(0.6D);
        Vec3 movement = new Vec3(step.x, Math.max(target.getDeltaMovement().y, 0.1D), step.z);
        if (mob.level().getBlockCollisions(target, target.getBoundingBox().expandTowards(movement)).iterator().hasNext()) {
            return;
        }
        target.setDeltaMovement(movement);
        target.hurtMarked = true;
        if (!(target instanceof Player)) {
            float yaw = (float) (Math.atan2(pull.z, pull.x) * (180.0D / Math.PI)) - 90.0F;
            target.setYRot(yaw);
            target.setYHeadRot(yaw);
        }
    }

    private static void fog(Mob mob, LivingEntity entity) {
        entity.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 0), mob);
        entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 0), mob);
    }

    static boolean wounded(LivingEntity entity) {
        return entity.getLastHurtByMob() != null
                && entity.tickCount - entity.getLastHurtByMobTimestamp() < WOUND_TICKS
                || entity.hurtTime > 0;
    }
}
