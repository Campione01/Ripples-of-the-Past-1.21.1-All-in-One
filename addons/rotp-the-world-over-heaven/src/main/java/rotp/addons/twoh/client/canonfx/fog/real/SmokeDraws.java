package rotp.addons.twoh.client.canonfx.fog.real;

/**
 * What the smoke lane's effects hand to the shared primitives each frame (CANON-FX.md 12.3), in world coordinates and
 * linear colour, so the effects' maths stay pure and checkable against realm/tools/realfx_items.py value by value.
 * The client turns them into calls of the shared batches (soft sprites, ribbons, point lights).
 */
public final class SmokeDraws {
    private SmokeDraws() {}

    /**
     * A soft smoke puff into the volume layer (realfx.sprite with smoke): albedo (linear, lit by the sky on the CPU),
     * opacity at its centre, a puff shape picked by the seed and turned by rot, faded against the scene over soft blocks.
     */
    public record Smoke(double x, double y, double z, float radius, float r, float g, float b, float alpha, int seed,
                        float rot, float soft) {}

    /** An emissive point into the emission layer (realfx.sprite with emit): linear HDR colour times intensity. */
    public record Glow(double x, double y, double z, float radius, float r, float g, float b, float intensity) {}

    /**
     * A segment of light into the line layer (realfx.ribbon): core and glow colours, intensities, widths in blocks;
     * i0 and i1 the intensity at each end.
     */
    public record Line(double ax, double ay, double az, double bx, double by, double bz, float coreR, float coreG,
                       float coreB, float coreI, float coreW, float glowR, float glowG, float glowB, float glowI,
                       float glowW, float i0, float i1) {}

    /** A point light thrown on the finished image (realfx.inject): I / (1 + d^2 / r0^2), gone by rMax. */
    public record Light(double x, double y, double z, float r, float g, float b, float intensity, float r0, float rMax) {}

    /** The sky a smoke sprite sees (realfx.sprite): ambient + sun x (0.5 + 0.5 max(0, sun y)) x 0.6, per channel. */
    public static float[] spriteLight(float[] sunDir, float[] sun, float[] ambient) {
        float k = (0.5F + 0.5F * Math.max(0.0F, sunDir[1])) * 0.6F;
        return new float[] {ambient[0] + sun[0] * k, ambient[1] + sun[1] * k, ambient[2] + sun[2] * k};
    }
}
