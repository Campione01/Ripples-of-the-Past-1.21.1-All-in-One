package rotp.addons.tusk.ability;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class Act1PointShot {
    public static final Vec3 RIGHT_FINGER = new Vec3(0.519, -0.2929, -0.913);
    public static final Vec3 LEFT_FINGER = new Vec3(-0.5345, -0.3017, -0.9251);

    private Act1PointShot() {}

    public static Vec3 viewMuzzle(LivingEntity user) {
        return viewMuzzle(user, user.getMainArm());
    }

    public static Vec3 viewMuzzle(LivingEntity user, HumanoidArm arm) {
        Vec3 finger = arm == HumanoidArm.RIGHT ? RIGHT_FINGER : LEFT_FINGER;
        Vec3 forward = user.getLookAngle();
        Vec3 right = Vec3.directionFromRotation(0.0F, user.getYRot() + 90.0F);
        Vec3 up = right.cross(forward).normalize();
        return user.getEyePosition().add(right.scale(finger.x)).add(up.scale(finger.y)).add(forward.scale(-finger.z));
    }

    public static Vec3 muzzle(LivingEntity user) {
        return muzzle(user, user.getMainArm());
    }

    public static Vec3 muzzle(LivingEntity user, HumanoidArm arm) {
        Vec3 eye = user.getEyePosition();
        Vec3 tip = viewMuzzle(user, arm);
        BlockHitResult obstruction = user.level().clip(new ClipContext(eye, tip, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
        return obstruction.getType() == HitResult.Type.BLOCK
                ? obstruction.getLocation().subtract(tip.subtract(eye).normalize().scale(0.02))
                : tip;
    }

    public static LivingEntity aimView(LivingEntity user) {
        StandPower power = StandPower.get(user);
        if (power != null && power.isSummoned() && power.getSummonedStandEntity() instanceof TuskEntity stand
                && stand.isManuallyControlled() && stand.getUser() == user && stand.isAlive() && !stand.isRemoved()) {
            return stand;
        }
        return user;
    }

    public static Vec3 aimPoint(LivingEntity user) {
        LivingEntity view = aimView(user);
        Vec3 eye = view.getEyePosition();
        Vec3 end = eye.add(view.getLookAngle().normalize().scale(64.0));
        BlockHitResult block = user.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, view));
        Vec3 limit = block.getType() == HitResult.Type.BLOCK ? block.getLocation() : end;
        if (TuskAddon.act(user) != TuskAddon.ACT_1) {
            return limit;
        }

        Vec3 hit = limit;
        double nearest = eye.distanceToSqr(limit);
        for (Entity target : user.level().getEntities(user, new AABB(eye, limit).inflate(1.0),
                entity -> entity.isPickable() && !entity.isSpectator() && !entity.isPassengerOfSameVehicle(user)
                        && (!(entity instanceof StandEntity stand) || stand.getUser() != user))) {
            Vec3 intersection = target.getBoundingBox().clip(eye, limit).orElse(null);
            if (intersection != null && eye.distanceToSqr(intersection) < nearest) {
                nearest = eye.distanceToSqr(intersection);
                hit = intersection;
            }
        }
        return hit;
    }

    public static Vec3 direction(LivingEntity user, Vec3 muzzle) {
        Vec3 delta = aimPoint(user).subtract(muzzle);
        return delta.lengthSqr() > 1.0E-8 ? delta.normalize() : aimView(user).getLookAngle().normalize();
    }
}
