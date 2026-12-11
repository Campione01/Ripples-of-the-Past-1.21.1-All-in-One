package rotp.addons.tusk.util;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class ExecutionShot {
    public static float preparation(float age) {
        float p = Math.max(0.0F, Math.min(1.0F, (age - (MountedExecutionAnimation.FIRE - 4.0F)) / 4.0F));
        return p * p * (3.0F - 2.0F * p);
    }

    public static Vec3 camera(LivingEntity user, float age) {
        MountedExecutionAnimation.Pose pose = MountedExecutionAnimation.at(age);
        Vec3 forward = Vec3.directionFromRotation(0.0F, user.getYRot());
        return user.getEyePosition().add(forward.scale(pose.back())).add(0.0, pose.lift(), 0.0);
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

    public static Vec3 direction(LivingEntity user, Vec3 muzzle, float age) {
        Vec3 eye = camera(user, age);
        Vec3 end = eye.add(user.getLookAngle().scale(64.0));
        BlockHitResult wall = user.level().clip(new ClipContext(eye, end, Block.COLLIDER, Fluid.NONE, user));
        Vec3 target = wall.getType() == Type.BLOCK ? wall.getLocation() : end;
        Vec3 delta = target.subtract(muzzle);
        return delta.lengthSqr() > 1.0E-8 ? delta.normalize() : user.getLookAngle().normalize();
    }

    private ExecutionShot() {
    }
}
