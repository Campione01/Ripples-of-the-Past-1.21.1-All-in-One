package rotp.addons.twoh.overwrite.conversion.portal;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The room a walking portal fills around its bearer's feet, in blocks. It turns with the bearer: {@code halfWidth} lies
 * across the view, {@code halfDepth} along it.
 */
public record PortalSpace(double halfWidth, double halfDepth, double bottom, double top) {

    /** The upright box that holds this room for a bearer at these feet, turned by this yaw in degrees. */
    public AABB around(Vec3 feet, float yaw) {
        double cos = Math.abs(Mth.cos(yaw * Mth.DEG_TO_RAD));
        double sin = Math.abs(Mth.sin(yaw * Mth.DEG_TO_RAD));
        double x = halfWidth * cos + halfDepth * sin;
        double z = halfWidth * sin + halfDepth * cos;
        return new AABB(feet.x - x, feet.y + bottom, feet.z - z, feet.x + x, feet.y + top, feet.z + z);
    }

    /** Whether this body reaches into the room of a bearer at these feet, turned by this yaw in degrees. */
    public boolean touches(Vec3 feet, float yaw, AABB body) {
        if (!around(feet, yaw).intersects(body)) return false;
        double cos = Mth.cos(yaw * Mth.DEG_TO_RAD);
        double sin = Mth.sin(yaw * Mth.DEG_TO_RAD);
        double x = body.getCenter().x - feet.x;
        double z = body.getCenter().z - feet.z;
        double halfX = body.getXsize() / 2;
        double halfZ = body.getZsize() / 2;
        return Math.abs(x * cos + z * sin) < halfWidth + halfX * Math.abs(cos) + halfZ * Math.abs(sin)
                && Math.abs(z * cos - x * sin) < halfDepth + halfX * Math.abs(sin) + halfZ * Math.abs(cos);
    }
}
