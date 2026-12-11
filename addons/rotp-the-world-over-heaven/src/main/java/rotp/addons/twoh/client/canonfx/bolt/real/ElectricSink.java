package rotp.addons.twoh.client.canonfx.bolt.real;

/**
 * What the electric effects draw in one frame (CANON-FX.md 12.4.1, 12.4.8), in world coordinates and linear colour; one
 * call per prototype call (realm/tools/realfx.py ribbon, sprite, inject; the lane's realfx_electric.py scorch, flake,
 * heat), so a recording of them can be compared with the prototype's. {@link FrameSink} hands them to the shared batch.
 */
public interface ElectricSink {
    /**
     * A segment of a line of light (realfx.ribbon): the core {@code coreI exp(-(d/coreW)^2)} and the glow
     * {@code glowI / (1 + (d/glowW)^2)}, both times the intensity from {@code i0} at a to {@code i1} at b; the medium
     * around it (tint, opacity {@code tintA}). The shared lines draw a core and a glow as separate instances.
     */
    void ribbon(double ax, double ay, double az, double bx, double by, double bz,
                float coreR, float coreG, float coreB, float coreI, float coreW,
                float glowR, float glowG, float glowB, float glowI, float glowW,
                float tintR, float tintG, float tintB, float tintA, float i0, float i1);

    /** A round emissive sprite: radius in blocks, colour times intensity into the emission. */
    void glow(double x, double y, double z, float radius, float r, float g, float b, float intensity);

    /**
     * A soft puff of smoke or dust: albedo (linear), opacity at its centre, the baked puff {@code seed} (mod 16) turned by
     * {@code rot}, lit by the sky when {@code skyLit}, faded where it meets the scene over {@code soft} blocks.
     */
    void smoke(double x, double y, double z, float radius, float r, float g, float b, float alpha, int seed, float rot,
               float soft, boolean skyLit);

    /** A flake of dust or ash: a small turned square of this albedo (linear), lit by the sky when {@code skyLit}. */
    void flake(double x, double y, double z, float radius, float rot, float r, float g, float b, float alpha, float soft,
               boolean skyLit);

    /** A glowing flake (an ember): the same shape into the emission. */
    void flakeGlow(double x, double y, double z, float radius, float rot, float r, float g, float b, float intensity);

    /** A point light thrown on the scene after the fact (realfx.inject). */
    void light(double x, double y, double z, float r, float g, float b, float intensity, float r0, float rMax);

    /** A strike's scorch and, while they glow, its embers, on the ground at (x, y, z), at this age and strength. */
    void scorch(double x, double y, double z, float seedPhase, float age, float level);

    /** Heat shimmer over a box: amplitude in pixels at 800 high, at time t. */
    void heat(double x0, double y0, double z0, double x1, double y1, double z1, float ampPx, float t);

    /**
     * Light given off by the surfaces round (x, y, z) within {@code bound} and {@code tolerance} in height
     * (realfx.gpu_surface_glow): up to three Gaussians, rgb x intensity and radius each (12 floats), times amount.
     */
    void surfaceGlow(double x, double y, double z, float bound, float tolerance, float[] gaussians, float amount);

    /**
     * A refracting ring in the plane with unit normal n (realfx.gpu_ring): radius and width in blocks, lens strength,
     * vapour opacity, the vapour noise's offset.
     */
    void ring(double x, double y, double z, float nx, float ny, float nz, float radius, float width, float strength,
              float vapour, float noiseOffset);
}
