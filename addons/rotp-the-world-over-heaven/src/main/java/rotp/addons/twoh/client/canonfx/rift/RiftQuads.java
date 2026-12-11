package rotp.addons.twoh.client.canonfx.rift;

import net.minecraft.world.phys.Vec3;

/**
 * The four corners of a rift element (CANON-FX.md 3.7), camera-relative, with their atlas coordinates: a crack or a
 * blotch flat on the ground, its length along x turned by quarter turns (the sprite's texels stay on the world's grid); a
 * shard upright, turning slowly about its vertical axis and bobbing.
 */
public final class RiftQuads {
    static final float SHARD_SPIN = 0.02F;
    static final float SHARD_BOB = 0.15F;
    static final float SHARD_BOB_TICKS = 80.0F;

    private RiftQuads() {}

    /** x, y, z, u, v for each of the 4 corners, wound counter-clockwise seen from above (from the front for a shard). */
    public static float[] corners(RiftFx.Drawn d, Vec3 camera, float now) {
        RiftLayout.Element e = d.element();
        int s = e.sprite();
        float u0 = RiftAtlas.u0(s);
        float u1 = RiftAtlas.u1(s);
        float v0 = RiftAtlas.v0(s);
        float v1 = RiftAtlas.v1(s);
        float cx = (float) (d.x() - camera.x);
        float cy = (float) (d.y() - camera.y);
        float cz = (float) (d.z() - camera.z);
        float[] out = new float[20];
        if (e.kind() == 1) {
            float w = e.size();
            float h = w / RiftAtlas.aspect(s);
            double yaw = e.yaw() + now * SHARD_SPIN;
            float ca = (float) Math.cos(yaw) * w * 0.5F;
            float sa = (float) Math.sin(yaw) * w * 0.5F;
            float bob = SHARD_BOB * (float) Math.sin(2 * Math.PI * now / SHARD_BOB_TICKS + e.yaw() * 3.0);
            float top = cy + bob + h * 0.5F;
            float bottom = cy + bob - h * 0.5F;
            put(out, 0, cx - ca, top, cz - sa, u0, v0);
            put(out, 1, cx - ca, bottom, cz - sa, u0, v1);
            put(out, 2, cx + ca, bottom, cz + sa, u1, v1);
            put(out, 3, cx + ca, top, cz + sa, u1, v0);
            return out;
        }
        float hx = e.size() * 0.5F;
        float hz = e.size() / RiftAtlas.aspect(s) * 0.5F;
        float[][] local = {{-hx, -hz}, {-hx, hz}, {hx, hz}, {hx, -hz}};
        float[][] uv = {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
        for (int i = 0; i < 4; i++) {
            float x = local[i][0];
            float z = local[i][1];
            for (int r = 0; r < (e.rot() & 3); r++) {
                float t = x;
                x = -z;
                z = t;
            }
            put(out, i, cx + x, cy, cz + z, uv[i][0], uv[i][1]);
        }
        return out;
    }

    private static void put(float[] out, int i, float x, float y, float z, float u, float v) {
        out[i * 5] = x;
        out[i * 5 + 1] = y;
        out[i * 5 + 2] = z;
        out[i * 5 + 3] = u;
        out[i * 5 + 4] = v;
    }
}
