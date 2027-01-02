package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Posed geometry in blocks relative to the body's feet, as recorded. Drawing moves only the positions: a face keeps its UV,
 * colour, light and normal. T is the actual render type, opaque to the geometry and to server-side tests.
 */
final class FrozenMesh<T> {
    record Vertex(float x, float y, float z, float u, float v, int color, int light, float nx, float ny, float nz) {
        private Vector3f at() {
            return new Vector3f(x, y, z);
        }
    }

    record Cell(Vertex a, Vertex b, Vertex c, Vertex d) {}

    final Map<T, List<Cell>> layers = new LinkedHashMap<>();
    private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
    private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
    private final Vector3f weighed = new Vector3f();
    private float area;

    void add(T layer, Vertex a, Vertex b, Vertex c, Vertex d) {
        Vector3f middle = new Vector3f();
        for (Vertex corner : new Vertex[] {a, b, c, d}) {
            minX = Math.min(minX, corner.x);
            minY = Math.min(minY, corner.y);
            minZ = Math.min(minZ, corner.z);
            maxX = Math.max(maxX, corner.x);
            maxY = Math.max(maxY, corner.y);
            maxZ = Math.max(maxZ, corner.z);
            middle.add(corner.at());
        }
        float large = c.at().sub(a.at()).cross(d.at().sub(b.at())).length() * 0.5F;
        weighed.add(middle.mul(0.25F * large));
        area += large;
        layers.computeIfAbsent(layer, key -> new ArrayList<>()).add(new Cell(a, b, c, d));
    }

    /** The recorded extent from the feet, or null when nothing textured was recorded. */
    @Nullable
    AABB bounds() {
        return minX > maxX ? null : new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /** The middle of its faces, each as much as it is large, from the feet; null where it has none. */
    @Nullable
    Vec3 middle() {
        return area <= 0.0F ? null : new Vec3(weighed.x / area, weighed.y / area, weighed.z / area);
    }

    /** Where a recorded point {@code p} (x, y, z, camera-relative) is drawn: shrunk toward the centre by {@code scale}. */
    static void place(float[] p, float cx, float cy, float cz, float scale) {
        p[0] = cx + (p[0] - cx) * scale;
        p[1] = cy + (p[1] - cy) * scale;
        p[2] = cz + (p[2] - cz) * scale;
    }
}
