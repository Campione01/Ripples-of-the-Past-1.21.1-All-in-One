package rotp.addons.tusk.client.render.nail;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.client.fx.PixelFx;

/**
 * The ACT1 shot's trail on a pixel grid (the project art rule): the flight path walked cell by cell on a grid fixed in
 * the world, each cell lit once, drawn as a square facing the camera. The older half is one pixel wide and faint, the
 * newer half two pixels and brighter, in quarter-step opacity.
 */
public final class PixelTrail {
    /** One texture pixel of a block. */
    public static final double CELL = 1.0 / 16.0;
    private static final LongOpenHashSet SEEN = new LongOpenHashSet();

    private PixelTrail() {}

    /** Receives a lit cell's centre (world) and side. */
    @FunctionalInterface
    public interface Sink {
        void cell(double x, double y, double z, double size, float alpha);
    }

    /** The newer half's segments are two cells wide, on a grid of two cells. */
    public static boolean wide(int segment, int segments) {
        return segment * 2 > segments;
    }

    public static float alpha(int segment, int segments) {
        return PixelFx.stepAlpha(wide(segment, segments) ? 0.5F : 0.25F);
    }

    /** Render thread only (reuses one set): each segment sampled at a quarter cell, every cell it passes lit once. */
    public static void cells(List<Vec3> points, Sink sink) {
        if (points.size() < 2) {
            return;
        }
        SEEN.clear();
        Vec3 first = points.get(0);
        int segments = points.size() - 1;
        for (int i = 1; i < points.size(); i++) {
            boolean wide = wide(i, segments);
            double grid = wide ? CELL * 2.0 : CELL;
            float alpha = alpha(i, segments);
            Vec3 a = points.get(i - 1);
            Vec3 b = points.get(i);
            int steps = Math.max(1, (int) Math.ceil(a.distanceTo(b) / (CELL * 0.25)));
            for (int s = 0; s <= steps; s++) {
                Vec3 p = a.lerp(b, (double) s / steps);
                long gx = (long) Math.floor(p.x / grid);
                long gy = (long) Math.floor(p.y / grid);
                long gz = (long) Math.floor(p.z / grid);
                long ox = gx - (long) Math.floor(first.x / grid);
                long oy = gy - (long) Math.floor(first.y / grid);
                long oz = gz - (long) Math.floor(first.z / grid);
                long key = (wide ? 1L : 0L) << 63 | (ox & 0x1FFFFF) << 42 | (oy & 0x1FFFFF) << 21 | oz & 0x1FFFFF;
                if (SEEN.add(key)) {
                    sink.cell((gx + 0.5) * grid, (gy + 0.5) * grid, (gz + 0.5) * grid, grid, alpha);
                }
            }
        }
    }
}
