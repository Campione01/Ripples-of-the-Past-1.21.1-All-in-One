package com.cheaptrick.addon.logic;

import javax.annotation.Nullable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class BackGeometry {
    private static final double BODY_BOTTOM = 0.75;
    private static final double BODY_TOP = 1.50;
    private static final double CROUCH_DROP = 0.30;

    @Nullable
    static Vec3 standingBackHit(Vec3 feet, double scale, float bodyYaw, boolean crouching, Vec3 eye, Vec3 look,
            double maxDistance, double halfAngle, double areaWidth, double areaHeight, double tolerance) {
        double yaw = Math.toRadians(bodyYaw);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(forward.z, 0, -forward.x);
        Vec3 fromFeet = eye.subtract(feet);
        Vec3 localEye = new Vec3(fromFeet.dot(right), fromFeet.y, fromFeet.dot(forward));
        double horizontal = localEye.horizontalDistance();
        if (horizontal < 1.0E-4 || -localEye.z / horizontal < Math.cos(Math.toRadians(halfAngle))) {
            return null;
        }

        Vec3 localLook = new Vec3(look.dot(right), look.y, look.dot(forward));
        if (localLook.z <= 0) {
            return null;
        }
        double drop = crouching ? CROUCH_DROP : 0;
        double halfWidth = areaWidth * scale / 2;
        AABB back = new AABB(-halfWidth, BODY_BOTTOM * scale - drop, -0.225 * scale,
                halfWidth, Math.min(BODY_BOTTOM + areaHeight, BODY_TOP) * scale - drop, -0.075 * scale).inflate(tolerance);
        double distance = closestHit(back, localEye, localLook, maxDistance);
        return Double.isNaN(distance) ? null : eye.add(look.normalize().scale(distance));
    }

    @Nullable
    static Vec3 horizontalBackHit(AABB body, Vec3 eye, Vec3 look, double maxDistance, double tolerance) {
        AABB back = new AABB(body.minX, body.maxY - 0.30, body.minZ,
                body.maxX, body.maxY, body.maxZ).inflate(tolerance);
        if (eye.y < back.maxY) {
            return null;
        }
        double distance = closestHit(back, eye, look, maxDistance);
        return Double.isNaN(distance) ? null : eye.add(look.normalize().scale(distance));
    }

    private static double closestHit(AABB bounds, Vec3 origin, Vec3 look, double maxDistance) {
        if (look.lengthSqr() < 1.0E-12) {
            return Double.NaN;
        }
        Vec3 ray = look.normalize();
        double[] interval = {0, maxDistance};
        if (intersectSlab(origin.x, ray.x, bounds.minX, bounds.maxX, interval)
                && intersectSlab(origin.y, ray.y, bounds.minY, bounds.maxY, interval)
                && intersectSlab(origin.z, ray.z, bounds.minZ, bounds.maxZ, interval)) {
            return interval[0];
        }
        return Double.NaN;
    }

    private static boolean intersectSlab(double start, double direction, double min, double max, double[] interval) {
        if (Math.abs(direction) < 1.0E-9) {
            return start >= min && start <= max;
        }
        double first = (min - start) / direction;
        double second = (max - start) / direction;
        interval[0] = Math.max(interval[0], Math.min(first, second));
        interval[1] = Math.min(interval[1], Math.max(first, second));
        return interval[0] <= interval[1];
    }
}
