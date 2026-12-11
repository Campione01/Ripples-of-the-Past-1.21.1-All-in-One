package rotp.addons.tusk.util;

import rotp.addons.tusk.entity.SurfacePath;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class HoleSurfaceFrame {
    private HoleSurfaceFrame() {
    }

    public static Quaternionf turn(Direction from, Direction to, Vec3 tangent) {
        Vec3 a = SurfacePath.normal(from);
        Vec3 b = SurfacePath.normal(to);
        if (from == to) {
            return new Quaternionf();
        } else if (from == to.getOpposite()) {
            Vec3 axis = tangent.subtract(a.scale(tangent.dot(a))).normalize();
            if (axis.lengthSqr() < 0.5) {
                axis = a.cross(Math.abs(a.y) < 0.5 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0)).normalize();
            }

            return new Quaternionf().rotationAxis((float) Math.PI, (float)axis.x, (float)axis.y, (float)axis.z);
        } else {
            return new Quaternionf().rotationTo((float) a.x, (float) a.y, (float) a.z, (float) b.x, (float) b.y, (float) b.z);
        }
    }

    public static Vec3 rotate(Quaternionf q, Vec3 v) {
        Vector3f r = q.transform(new Vector3f((float)v.x, (float)v.y, (float)v.z));
        return new Vec3(r.x, r.y, r.z);
    }

    public static Vec3 transport(Vec3 wish, Direction from, Direction to) {
        return rotate(turn(from, to, wish), wish);
    }

    public static Vec3 movement(Quaternionf frame, float yaw, float forward, float left) {
        double angle = Math.toRadians(yaw);
        double length = Math.max(1.0, Math.hypot(forward, left));
        return rotate(
            frame,
            new Vec3(
                (-Math.sin(angle) * forward + Math.cos(angle) * left) / length,
                0.0,
                (Math.cos(angle) * forward + Math.sin(angle) * left) / length
            )
        );
    }

    public static Vector3f angles(Quaternionf rotation, float fallbackYaw) {
        Vec3 look = rotate(rotation, new Vec3(0.0, 0.0, 1.0));
        Vec3 up = rotate(rotation, new Vec3(0.0, 1.0, 0.0));
        Vec3 left = rotate(rotation, new Vec3(1.0, 0.0, 0.0));
        double yaw = look.horizontalDistance() > 1.0E-5 ? Math.atan2(-look.x, look.z) : Math.toRadians(fallbackYaw);
        double pitch = Math.atan2(-look.y, look.horizontalDistance());
        Vec3 baseUp = new Vec3(-Math.sin(yaw) * Math.sin(pitch), Math.cos(pitch), Math.cos(yaw) * Math.sin(pitch));
        double roll = Math.atan2(left.dot(baseUp), up.dot(baseUp));
        return new Vector3f((float)Math.toDegrees(pitch), (float)Math.toDegrees(yaw), (float)Math.toDegrees(roll));
    }
}
