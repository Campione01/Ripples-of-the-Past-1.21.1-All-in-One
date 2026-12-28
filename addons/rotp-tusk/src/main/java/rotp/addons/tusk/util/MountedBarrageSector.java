package rotp.addons.tusk.util;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class MountedBarrageSector {
    public static final double RANGE = 5.0;
    public static final double HALF_ANGLE = Math.PI / 3;
    private static final double EPSILON = 1.0E-8;

    private MountedBarrageSector() {}

    public static boolean intersects(Vec3 origin, Vec3 direction, AABB box, double size) {
        double range = RANGE * size;
        if (box.maxY < origin.y - 1.5 * size || box.minY > origin.y + 2.5 * size) {
            return false;
        }
        Vec3 forward = direction.multiply(1.0, 0.0, 1.0).normalize();
        if (forward.lengthSqr() < 0.001) {
            return false;
        }

        double x = Math.clamp(origin.x, box.minX, box.maxX);
        double z = Math.clamp(origin.z, box.minZ, box.maxZ);
        if (inside(x - origin.x, z - origin.z, forward, range)) {
            return true;
        }
        for (double cornerX : new double[] {box.minX, box.maxX}) {
            for (double cornerZ : new double[] {box.minZ, box.maxZ}) {
                if (inside(cornerX - origin.x, cornerZ - origin.z, forward, range)) {
                    return true;
                }
            }
        }

        AABB slab = new AABB(box.minX, origin.y - size, box.minZ, box.maxX, origin.y + size, box.maxZ);
        double cos = Math.cos(HALF_ANGLE);
        for (double sign : new double[] {-1.0, 1.0}) {
            double sin = Math.sin(HALF_ANGLE) * sign;
            Vec3 end = origin.add((forward.x * cos - forward.z * sin) * range, 0.0,
                    (forward.x * sin + forward.z * cos) * range);
            if (slab.clip(origin, end).isPresent()) {
                return true;
            }
        }
        return false;
    }

    private static boolean inside(double x, double z, Vec3 forward, double range) {
        double distanceSqr = x * x + z * z;
        return distanceSqr <= range * range + EPSILON && (distanceSqr < EPSILON
                || (x * forward.x + z * forward.z) / Math.sqrt(distanceSqr) >= Math.cos(HALF_ANGLE) - EPSILON);
    }
}
