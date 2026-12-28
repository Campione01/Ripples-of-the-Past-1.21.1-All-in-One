package rotp.addons.twoh.client.selfoverwrite;

import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;

/**
 * Draws the same picture smaller round one point: every place and size shrinks towards it by one factor. Round the eye that
 * changes nothing on the screen but the depth, and the light before the user's own eyes belongs in front of the wall they
 * stand at and of the fist that strikes them. Point lights stay where they are, since they fall on the world.
 */
class NearSink implements ElectricSink {
    /** What is left of the distance for the light before the user's own eyes. */
    static final double OWN_EYES_SHARE = 0.4;

    private final ElectricSink out;
    /** A place p is drawn at {@code p * share + shift}. */
    private final double share;
    private final Vec3 shift;
    private final double lightReach;

    /**
     * @param nearness what is left of the distance to {@code eye}
     * @param size     of the picture round its own {@code middle}, as a multiple: with its lines, its lens and the reach of
     *                 its light, which another scale of the picture would leave as they are
     */
    NearSink(ElectricSink out, Vec3 eye, double nearness, Vec3 middle, double size) {
        this.out = out;
        share = nearness * size;
        shift = eye.scale(1.0 - nearness).add(middle.scale(nearness - share));
        lightReach = size;
    }

    /** For the user's own eyes. */
    static NearSink before(ElectricSink out, Vec3 eye) {
        return new NearSink(out, eye, OWN_EYES_SHARE, eye, 1.0);
    }

    private double x(double x) {
        return x * share + shift.x;
    }

    private double y(double y) {
        return y * share + shift.y;
    }

    private double z(double z) {
        return z * share + shift.z;
    }

    private float size(float blocks) {
        return (float) (blocks * share);
    }

    @Override
    public void ribbon(double ax, double ay, double az, double bx, double by, double bz, float coreR, float coreG, float coreB,
                       float coreI, float coreW, float glowR, float glowG, float glowB, float glowI, float glowW, float tintR,
                       float tintG, float tintB, float tintA, float i0, float i1) {
        out.ribbon(x(ax), y(ay), z(az), x(bx), y(by), z(bz), coreR, coreG, coreB, coreI, size(coreW), glowR, glowG, glowB,
                glowI, size(glowW), tintR, tintG, tintB, tintA, i0, i1);
    }

    @Override
    public void glow(double x, double y, double z, float radius, float r, float g, float b, float intensity) {
        out.glow(x(x), y(y), z(z), size(radius), r, g, b, intensity);
    }

    @Override
    public void smoke(double x, double y, double z, float radius, float r, float g, float b, float alpha, int seed, float rot,
                      float soft, boolean skyLit) {
        out.smoke(x(x), y(y), z(z), size(radius), r, g, b, alpha, seed, rot, size(soft), skyLit);
    }

    @Override
    public void flake(double x, double y, double z, float radius, float rot, float r, float g, float b, float alpha, float soft,
                      boolean skyLit) {
        out.flake(x(x), y(y), z(z), size(radius), rot, r, g, b, alpha, size(soft), skyLit);
    }

    @Override
    public void flakeGlow(double x, double y, double z, float radius, float rot, float r, float g, float b, float intensity) {
        out.flakeGlow(x(x), y(y), z(z), size(radius), rot, r, g, b, intensity);
    }

    @Override
    public void light(double x, double y, double z, float r, float g, float b, float intensity, float r0, float rMax) {
        out.light(x, y, z, r, g, b, intensity, (float) (r0 * lightReach), (float) (rMax * lightReach));
    }

    @Override
    public void scorch(double x, double y, double z, float seedPhase, float age, float level) {
        out.scorch(x, y, z, seedPhase, age, level);
    }

    @Override
    public void heat(double x0, double y0, double z0, double x1, double y1, double z1, float ampPx, float t) {
        out.heat(x(x0), y(y0), z(z0), x(x1), y(y1), z(z1), ampPx, t);
    }

    @Override
    public void surfaceGlow(double x, double y, double z, float bound, float tolerance, float[] gaussians, float amount) {
        out.surfaceGlow(x, y, z, bound, tolerance, gaussians, amount);
    }

    @Override
    public void ring(double x, double y, double z, float nx, float ny, float nz, float radius, float width, float strength,
                     float vapour, float noiseOffset) {
        // a lens bends by its strength over its width and its distance; its vapour's opacity is multiplied by the strength
        double bend = share * share;
        out.ring(x(x), y(y), z(z), nx, ny, nz, size(radius), size(width), (float) (strength * bend), (float) (vapour / bend),
                noiseOffset);
    }
}
