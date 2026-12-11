package rotp.addons.stand_bearing_creatures.entity.tactic;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

/**
 * Justice on a creature (Enya's fog, which puppets anyone with a wound): in combat, a fog around the user (darkness and
 * slowness for 5 seconds to its target and the players within 8 blocks); a target hurt in the last 5 seconds is
 * puppeted once per fog, pulled 2 blocks toward the user and turned to face it. One fog every 20 seconds. The add-on's
 * own moves act only for a player (JusticeAddon).
 */
public final class JusticeMobTactic implements MobStandTactic {
    static final String COOLDOWN = "rotp_mwp:justice_fog";
    static final int COOLDOWN_TICKS = 20 * 20;
    private static final double FOG_RANGE = 8.0D;
    private static final int WOUND_TICKS = 100;

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        LivingEntity target = context.target();
        if (!context.inCombat() || target == null || !TacticCooldowns.ready(mob, COOLDOWN)) {
            return false;
        }
        fog(mob, target);
        for (Player player : mob.level().getEntitiesOfClass(Player.class, mob.getBoundingBox().inflate(FOG_RANGE),
                player -> player != target && player.isAlive() && !player.isCreative() && !player.isSpectator())) {
            fog(mob, player);
        }
        if (wounded(target)) {
            Vec3 pull = mob.position().subtract(target.position());
            if (pull.lengthSqr() > 1.0E-6D) {
                Vec3 step = pull.normalize().scale(0.6D);
                target.setDeltaMovement(step.x, Math.max(target.getDeltaMovement().y, 0.1D), step.z);
                target.hurtMarked = true;
                float yaw = (float) (Math.atan2(pull.z, pull.x) * (180.0D / Math.PI)) - 90.0F;
                target.setYRot(yaw);
                target.setYHeadRot(yaw);
                if (target instanceof ServerPlayer player) {
                    // A player's view is his client's own; only this packet turns it.
                    player.lookAt(EntityAnchorArgument.Anchor.EYES, mob.getEyePosition());
                }
            }
        }
        TacticCooldowns.start(mob, COOLDOWN, COOLDOWN_TICKS);
        return true;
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
