package rotp.addons.twoh.client.selfoverwrite;

import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;

/**
 * Shows RealTrueHit's star, which is white hot for a hit, in the violet black of the Stand's aura and in a size of its own:
 * weak violet rays with the dark round them, on the palm that writes and at an item that is written on. Its lens, which bends
 * what lies behind it, falls: whoever overwrites themself is not bent.
 */
public final class VioletSink extends NearSink {
    private static final float MIDDLE = 0.05F;
    private static final float RAYS = 0.30F;
    private static final float GLOW_ROUND_THEM = 1.6F;
    private static final float DARK_ROUND_THEM = 0.6F;
    private static final float ON_THE_SURROUNDINGS = 0.25F;
    /** At an item the dark goes out with its line: from this intensity of the hit's own line down. */
    private static final float DARK_FROM = 3.0F;

    private final boolean darkGoesOut;

    /** On the palm that writes. */
    VioletSink(ElectricSink out, Vec3 eye, double nearness, Vec3 middle, double size) {
        this(out, eye, nearness, middle, size, false);
    }

    private VioletSink(ElectricSink out, Vec3 eye, double nearness, Vec3 middle, double size, boolean darkGoesOut) {
        super(out, eye, nearness, middle, size);
        this.darkGoesOut = darkGoesOut;
    }

    /** At an item, seen from farther off: places and sizes as they are, and no dark frame that stands when its light is gone. */
    public static ElectricSink over(ElectricSink out) {
        return new VioletSink(out, Vec3.ZERO, 1.0, Vec3.ZERO, 1.0, true);
    }

    @Override
    public void glow(double x, double y, double z, float radius, float r, float g, float b, float intensity) {
        float[] c = SelfOverwriteLight.LITE;
        super.glow(x, y, z, radius, c[0], c[1], c[2], intensity * MIDDLE);
    }

    @Override
    public void ribbon(double ax, double ay, double az, double bx, double by, double bz, float coreR, float coreG, float coreB,
                       float coreI, float coreW, float glowR, float glowG, float glowB, float glowI, float glowW, float tintR,
                       float tintG, float tintB, float tintA, float i0, float i1) {
        float[] light = SelfOverwriteLight.LITE;
        float[] dark = SelfOverwriteLight.INK;
        float left = darkGoesOut ? Math.min(coreI / DARK_FROM, 1.0F) : 1.0F;
        super.ribbon(ax, ay, az, bx, by, bz, light[0], light[1], light[2], coreI * RAYS, coreW, light[0], light[1], light[2],
                glowI * GLOW_ROUND_THEM, glowW, dark[0], dark[1], dark[2], DARK_ROUND_THEM * left * left, i0, i1);
    }

    @Override
    public void light(double x, double y, double z, float r, float g, float b, float intensity, float r0, float rMax) {
        float[] c = SelfOverwriteLight.LITE;
        super.light(x, y, z, c[0], c[1], c[2], intensity * ON_THE_SURROUNDINGS, r0, rMax);
    }

    @Override
    public void ring(double x, double y, double z, float nx, float ny, float nz, float radius, float width, float strength,
                     float vapour, float noiseOffset) {}
}
