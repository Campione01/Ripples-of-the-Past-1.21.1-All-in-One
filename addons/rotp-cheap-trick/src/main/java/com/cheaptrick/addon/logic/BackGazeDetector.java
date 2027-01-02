package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.api.CheapTricks;
import com.cheaptrick.addon.compat.RequiemCompat;
import com.cheaptrick.addon.compat.TwohCompat;
import com.cheaptrick.addon.config.CheapTrickConfig;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.entity.Humanoids;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.HitResultUtil;

final class BackGazeDetector {
    /**
     * Who of those asked for sees the back now, the nearest player before the nearest creature. Of a Stand steered from afar
     * it is the user.
     */
    @Nullable
    static LivingEntity detect(LivingEntity carrier, Predicate<LivingEntity> askedFor) {
        if (carrier.isSleeping() || carrier.getPose() == Pose.SLEEPING) {
            return null;
        }
        double maxDistance = CheapTrickConfig.gazeMaxDistance();
        ServerPlayer closestPlayer = null;
        Mob closestMob = null;
        double playerDistance = Double.POSITIVE_INFINITY;
        double mobDistance = Double.POSITIVE_INFINITY;
        for (LivingEntity eyes : carrier.level().getEntitiesOfClass(LivingEntity.class,
                carrier.getBoundingBox().inflate(maxDistance), entity -> !entity.isSleeping() && !entity.hasEffect(MobEffects.BLINDNESS))) {
            LivingEntity observer = whoSeesThrough(eyes, carrier);
            if (observer == null || observer == carrier || !canCarry(observer) || observer.isSleeping()
                    || observer.hasEffect(MobEffects.BLINDNESS) || !askedFor.test(observer)) {
                continue;
            }
            boolean player = observer instanceof ServerPlayer;
            double distance = eyes.distanceToSqr(carrier);
            double tolerance = player ? CheapTrickConfig.playerTolerance() : CheapTrickConfig.mobTolerance();
            if (distance >= (player ? playerDistance : mobDistance)
                    || !seesBack(eyes, carrier, maxDistance, tolerance) || !CheapTricks.isWitness(observer, carrier)) {
                continue;
            }
            if (observer instanceof ServerPlayer serverPlayer) {
                closestPlayer = serverPlayer;
                playerDistance = distance;
            } else if (observer instanceof Mob mob) {
                closestMob = mob;
                mobDistance = distance;
            }
        }
        return closestPlayer != null ? closestPlayer : closestMob;
    }

    /**
     * Whose look the look of these eyes is; null for nobody's. Whoever steers a Stand from afar sees through it and not from
     * their own body; their own back it does not betray, whatever it does there. A Stand that acts by itself has no look.
     */
    @Nullable
    private static LivingEntity whoSeesThrough(LivingEntity eyes, LivingEntity carrier) {
        if (eyes instanceof StandEntity stand) {
            // The owner's rule: every Stand but the carrier's own. An exception for a helper's would be made here.
            return stand.isManuallyControlled() && stand.getUser() != carrier ? stand.getUser() : null;
        }
        return CheapTrickBodies.steersAStand(eyes) ? null : eyes;
    }

    /** Whether Cheap Trick can sit on this one's back. */
    static boolean canCarry(LivingEntity being) {
        if (!being.isAlive() || being.isSpectator() || being instanceof StandEntity || isSheltered(being)) {
            return false;
        }
        if (being instanceof ServerPlayer player) {
            return CheapTrickManager.canReceive(player);
        }
        // A cow that happens to face the carrier's back is no witness. The core's humanoid and not_humanoid tags decide.
        return being instanceof Mob mob && !mob.isNoAi() && !(mob instanceof Warden)
                && CheapTrickConfig.isMobCategorySupported(mob.getType().getCategory())
                && mob.level() instanceof ServerLevel level && Humanoids.is(mob.getType(), level);
    }

    /**
     * Whom no harmful effect of a Stand reaches, or comes back from. Two are locked on all the same, for they have an answer
     * of their own to that: The World Over Heaven, who ends it at the touch, and Requiem, who holds it.
     */
    private static boolean isSheltered(LivingEntity being) {
        return PowerEffectImmunity.isProtected(being) && !TwohCompat.isUser(being) && !RequiemCompat.zeroes(being)
                && PowerEffectImmunity.test(new PowerEffectImmunity.Query(being, null, PowerClass.STAND,
                        CheapTrickAddon.CHEAP_TRICK.getId(), PowerEffectImmunity.Kind.STATE,
                        PowerEffectImmunity.Intent.HARMFUL, false, null)) != PowerEffectImmunity.Verdict.PASS;
    }

    private static boolean seesBack(LivingEntity observer, LivingEntity carrier, double maxDistance, double tolerance) {
        Vec3 eye = observer.getEyePosition();
        Vec3 look = observer.getViewVector(1);
        Pose pose = carrier.getPose();
        double scale = carrier instanceof Mob ? carrier.getBbHeight() / 1.8 : 1;
        Vec3 feet = carrier.position();
        if (carrier instanceof Mob) {
            // The donor plane is 0.15 blocks behind the player's centre. Use the mob's rear face.
            feet = feet.subtract(Vec3.directionFromRotation(0, carrier.yBodyRot)
                    .scale(carrier.getBbWidth() / 2 - 0.15 * scale));
        }
        Vec3 hit = pose == Pose.SWIMMING || pose == Pose.FALL_FLYING
                ? BackGeometry.horizontalBackHit(carrier.getBoundingBox(), eye, look, maxDistance, tolerance)
                : BackGeometry.standingBackHit(feet, scale, carrier.yBodyRot, pose == Pose.CROUCHING, eye, look,
                        maxDistance, CheapTrickConfig.gazeHalfAngle(), CheapTrickConfig.gazeAreaWidth(),
                        CheapTrickConfig.gazeAreaHeight(), tolerance);
        if (hit == null) {
            return false;
        }
        HitResult sight = HitResultUtil.clipBlocks(
                new ClipContext(eye, hit, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, observer), carrier.level());
        return sight.getType() == HitResult.Type.MISS && sight.getLocation().equals(hit);
    }
}
