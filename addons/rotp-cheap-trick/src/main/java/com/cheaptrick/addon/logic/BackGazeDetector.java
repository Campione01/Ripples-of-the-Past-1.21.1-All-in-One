package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.config.CheapTrickConfig;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.HitResultUtil;

final class BackGazeDetector {
    @Nullable
    static LivingEntity detect(LivingEntity carrier) {
        if (carrier.isSleeping() || carrier.getPose() == Pose.SLEEPING) {
            return null;
        }
        double maxDistance = CheapTrickConfig.gazeMaxDistance();
        ServerPlayer closestPlayer = null;
        Mob closestMob = null;
        double playerDistance = Double.POSITIVE_INFINITY;
        double mobDistance = Double.POSITIVE_INFINITY;
        for (LivingEntity observer : carrier.level().getEntitiesOfClass(LivingEntity.class,
                carrier.getBoundingBox().inflate(maxDistance), entity -> isCandidate(entity, carrier))) {
            boolean player = observer instanceof ServerPlayer;
            double distance = observer.distanceToSqr(carrier);
            double tolerance = player ? CheapTrickConfig.playerTolerance() : CheapTrickConfig.mobTolerance();
            if (distance >= (player ? playerDistance : mobDistance)
                    || !seesBack(observer, carrier, maxDistance, tolerance)) {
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

    private static boolean isCandidate(LivingEntity observer, LivingEntity carrier) {
        if (observer == carrier || !observer.isAlive() || observer.isSpectator() || observer.isSleeping()
                || observer instanceof StandEntity || observer.hasEffect(MobEffects.BLINDNESS)) {
            return false;
        }
        if (observer instanceof ServerPlayer player) {
            return CheapTrickManager.canReceive(player);
        }
        return observer instanceof Mob mob && !mob.isNoAi() && !(mob instanceof Warden)
                && CheapTrickConfig.isMobCategorySupported(mob.getType().getCategory());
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
