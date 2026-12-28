package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;

/**
 * Posed geometry in blocks relative to the body's feet, as recorded. Each textured face is subdivided once along its
 * two UV axes, so the body bends smoothly when it twists itself. Drawing moves only the positions: a cell keeps its UV,
 * colour, light and normal. T is the actual render type, opaque to the geometry and to server-side tests.
 */
final class FrozenMesh<T> {
    record Vertex(float x, float y, float z, float u, float v, int color, int light, float nx, float ny, float nz) {
        float distance(Vertex b) {
            return Mth.sqrt(Mth.square(x - b.x) + Mth.square(y - b.y) + Mth.square(z - b.z));
        }

        Vertex toward(Vertex b, float t) {
            if (t <= 0) return this;
            if (t >= 1) return b;
            return new Vertex(Mth.lerp(t, x, b.x), Mth.lerp(t, y, b.y), Mth.lerp(t, z, b.z),
                    Mth.lerp(t, u, b.u), Mth.lerp(t, v, b.v), FastColor.ARGB32.lerp(t, color, b.color),
                    FastColor.ARGB32.lerp(t, light, b.light),
                    Mth.lerp(t, nx, b.nx), Mth.lerp(t, ny, b.ny), Mth.lerp(t, nz, b.nz));
        }
    }

    record Cell(Vertex a, Vertex b, Vertex c, Vertex d) {}

    /** The body's own twist when the screen pass missed it: the region's half axes and strength, the camera's axes. */
    record Twist(double rx, double ry, double strength, Vector3f right, Vector3f up) {}

    final Map<T, List<Cell>> layers = new LinkedHashMap<>();
    private final float step;
    private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
    private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;

    FrozenMesh(float size) {
        step = Mth.clamp(size / 14F, 1F / 16F, 1F);
    }

    void add(T layer, Vertex a, Vertex b, Vertex c, Vertex d) {
        for (Vertex corner : new Vertex[] {a, b, c, d}) {
            minX = Math.min(minX, corner.x);
            minY = Math.min(minY, corner.y);
            minZ = Math.min(minZ, corner.z);
            maxX = Math.max(maxX, corner.x);
            maxY = Math.max(maxY, corner.y);
            maxZ = Math.max(maxZ, corner.z);
        }
        int cols = FxMath.cellsAlong(a.distance(b), step);
        int rows = FxMath.cellsAlong(a.distance(d), step);
        List<Cell> cells = layers.computeIfAbsent(layer, key -> new ArrayList<>());
        Vertex[] above = row(a, b, cols);
        for (int j = 1; j <= rows; j++) {
            float v = (float) j / rows;
            Vertex[] below = row(a.toward(d, v), b.toward(c, v), cols);
            for (int i = 0; i < cols; i++) {
                cells.add(new Cell(above[i], above[i + 1], below[i + 1], below[i]));
            }
            above = below;
        }
    }

    private static Vertex[] row(Vertex a, Vertex b, int cols) {
        Vertex[] row = new Vertex[cols + 1];
        for (int i = 0; i <= cols; i++) row[i] = a.toward(b, (float) i / cols);
        return row;
    }

    /** The recorded extent from the feet, or null when nothing textured was recorded. */
    @Nullable
    AABB bounds() {
        return minX > maxX ? null : new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Where a recorded point {@code p} (x, y, z, camera-relative) is drawn: shrunk toward the centre by {@code scale},
     * then, when the screen pass missed the frame, carried by the twirl on the camera plane through the centre.
     */
    static void place(float[] p, float cx, float cy, float cz, float scale, @Nullable Twist twist) {
        float dx = (p[0] - cx) * scale;
        float dy = (p[1] - cy) * scale;
        float dz = (p[2] - cz) * scale;
        if (twist != null) {
            Vector3f r = twist.right();
            Vector3f u = twist.up();
            double x = dx * r.x() + dy * r.y() + dz * r.z();
            double y = dx * u.x() + dy * u.y() + dz * u.z();
            double[] to = EraseTwirl.twist(x, y, twist.rx(), twist.ry(), twist.strength());
            float mx = (float) (to[0] - x);
            float my = (float) (to[1] - y);
            dx += r.x() * mx + u.x() * my;
            dy += r.y() * mx + u.y() * my;
            dz += r.z() * mx + u.z() * my;
        }
        p[0] = cx + dx;
        p[1] = cy + dy;
        p[2] = cz + dz;
    }
}
