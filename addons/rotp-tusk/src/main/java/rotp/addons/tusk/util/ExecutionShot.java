package rotp.addons.tusk.util;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class ExecutionShot {
    public static float preparation(float age) {
        float p = Math.max(0.0F, Math.min(1.0F, (age - (MountedExecutionAnimation.FIRE - 4.0F)) / 4.0F));
        return p * p * (3.0F - 2.0F * p);
    }

    public static Vec3 camera(LivingEntity user, float age) {
        MountedExecutionAnimation.Pose pose = MountedExecutionAnimation.at(age);
        Vec3 forward = Vec3.directionFromRotation(0.0F, user.getYRot());
        Vec3 offset = forward.scale(pose.back()).add(0.0, pose.lift(), 0.0);
        // Match the mounted camera when a low ceiling cuts the lift short.
        return ExecutionCameraClip.clip(user.getEyePosition(), offset, (from, to) -> {
            BlockHitResult hit = user.level().clip(new ClipContext(from, to, Block.VISUAL, Fluid.NONE, user));
            return hit.getType() == Type.BLOCK ? hit.getLocation() : null;
        });
    }

    public static Vec3 handOffset(float yaw, float age) {
        ExecutionPlayerPose.Exact arm = ExecutionPlayerPose.exact("rightArmLower", age);
        Vector3f finger = arm.rotation().transform(new Vector3f(0.0F, 6.0F, -1.2F)).add(arm.position()).div(16.0F);
        Matrix4f transform = playerRoot(yaw, age);
        Vector3f p = transform.transformPosition(finger);
        return new Vec3(p.x, p.y, p.z);
    }

    public static Matrix4f playerRoot(float yaw, float age) {
        MountedExecutionAnimation.Pose pose = MountedExecutionAnimation.at(age);
        Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
        Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0));
        return new Matrix4f()
                .translation((float)(forward.x * (double)pose.back()), pose.lift() + 1.0F, (float)(forward.z * (double)pose.back()))
                .rotate(new Quaternionf().rotationAxis((float)Math.toRadians((double)pose.roll()), (float)right.x, 0.0F, (float)right.z))
                .translate(0.0F, -1.0F, 0.0F)
                .rotateY((float)Math.toRadians((double)(180.0F - yaw)))
                .scale(-0.9375F, -0.9375F, 0.9375F)
                .translate(0.0F, -1.501F, 0.0F);
    }

    public static Vec3 bodyCenterOffset(float yaw, float age) {
        ExecutionPlayerPose.Exact torso = ExecutionPlayerPose.exact("torso", age);
        Vector3f p = torso.rotation().transform(new Vector3f(0.0F, -6.0F, 0.0F)).add(torso.position()).div(16.0F);
        playerRoot(yaw, age).transformPosition(p);
        return new Vec3(p.x, p.y, p.z);
    }

    public static Vec3 muzzle(LivingEntity user, float age) {
        Vec3 eye = camera(user, age);
        Vec3 tip = user.position().add(handOffset(user.getYRot(), age));
        BlockHitResult wall = user.level().clip(new ClipContext(eye, tip, Block.COLLIDER, Fluid.NONE, user));
        return wall.getType() == Type.BLOCK ? wall.getLocation().subtract(tip.subtract(eye).normalize().scale(0.02)) : tip;
    }

    public record Aim(Vec3 eye, Vec3 point, @Nullable LivingEntity target, @Nullable Entity contact) {
        public Aim(Vec3 eye, Vec3 point, @Nullable LivingEntity target) {
            this(eye, point, target, target);
        }

        public Vec3 direction(LivingEntity user, Vec3 muzzle) {
            Vec3 delta = point.subtract(muzzle);
            return delta.lengthSqr() > 1.0E-8 ? delta.normalize() : user.getLookAngle().normalize();
        }
    }

    public static Vec3 direction(LivingEntity user, Vec3 muzzle, float age) {
        return aim(user, age).direction(user, muzzle);
    }

    public static Aim aim(LivingEntity user, float age) {
        Aim raised = directAim(user, camera(user, age));
        if (raised.target() != null) {
            return raised;
        }

        // The lift can carry the reticle over the rider's original target, beyond the 32-block homing search.
        // Keep that exact hit only if the raised camera can still see it before its own obstruction.
        Aim rider = directAim(user, user.getEyePosition());
        if (rider.target() != null && raised.eye().distanceToSqr(rider.point()) < raised.eye().distanceToSqr(raised.point())
                && user.level().clip(new ClipContext(raised.eye(), rider.point(), Block.COLLIDER, Fluid.NONE, user))
                        .getType() == Type.MISS) {
            return new Aim(raised.eye(), rider.point(), rider.target(), rider.contact());
        }
        return raised;
    }

    /** The Golden Spin nail's direct ray uses the actual box, without the padding used for physical impacts. */
    public static Aim directAim(LivingEntity user, Vec3 eye) {
        Vec3 end = eye.add(user.getLookAngle().normalize().scale(64.0 * StandUserSize.stand(user).rangeScale()));
        BlockHitResult wall = user.level().clip(new ClipContext(eye, end, Block.COLLIDER, Fluid.NONE, user));
        Vec3 limit = wall.getType() == Type.BLOCK ? wall.getLocation() : end;
        return TargetContacts.nearestRay(user.level(), user, eye, limit, new AABB(eye, limit).inflate(1.0), 0.0,
                (contact, body) -> body instanceof LivingEntity target && target.isAlive() && !target.isSpectator()
                        && (!(target instanceof StandEntity stand) || stand.getUser() != user)
                        && !Act4AutoTargets.protectedTeam(user, target) && !Act4AutoTargets.friendly(user, target))
                .filter(hit -> hit.distanceSq() < eye.distanceToSqr(limit))
                .map(hit -> new Aim(eye, hit.hitPoint(), (LivingEntity) hit.owner(), hit.contact()))
                .orElseGet(() -> new Aim(eye, limit, null));
    }

    private ExecutionShot() {
    }
}
