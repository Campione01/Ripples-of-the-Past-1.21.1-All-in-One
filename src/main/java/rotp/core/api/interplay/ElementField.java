package rotp.core.api.interplay;

import net.minecraft.world.phys.Vec3;

/** Height zero denotes a sphere. For rain columns centre is the centre of the bottom face. */
public record ElementField(Vec3 center, double radius, double height, Element element) {
    public boolean contains(double x, double y, double z) {
        double dx = center.x - x, dy = y - center.y, dz = center.z - z;
        if (height > 0 && (dy < 0 || dy >= height)) return false;
        return dx * dx + dz * dz + (height > 0 ? 0 : dy * dy) <= radius * radius;
    }
}
