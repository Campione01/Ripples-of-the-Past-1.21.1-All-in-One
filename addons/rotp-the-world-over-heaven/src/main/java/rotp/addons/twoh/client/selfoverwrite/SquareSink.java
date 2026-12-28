package rotp.addons.twoh.client.selfoverwrite;

import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;

/**
 * The classic look of the act's light: what the realistic one draws in lines and glows, in small squares turned to the
 * viewer. Light on the surroundings, the shimmer and the refracting ring have no classic picture.
 */
final class SquareSink implements ElectricSink {
    static final float LINE_TEXEL_BLOCKS = 1.0F / 32.0F;
    /** The same on the screen for what is drawn that much nearer to the user's own eyes. */
    static final float OWN_EYES_TEXEL_BLOCKS = (float) (LINE_TEXEL_BLOCKS * NearSink.OWN_EYES_SHARE);
    private static final float FAINTEST = 0.1F;
    /** The realistic intensities run up to about these at full strength. */
    private static final float LINE_FULL = 1.1F;
    private static final float GLOW_FULL = 2.1F;
    private static final float FLAKE_FULL = 0.9F;

    /** One square facing the viewer: its middle in the world, half its side in blocks, colour, opacity. */
    interface Squares {
        void square(double x, double y, double z, float half, int rgb, float alpha);
    }

    private final Squares out;
    private final float lineTexel;

    /** @param lineTexel the side of the squares a line is made of, in blocks */
    SquareSink(Squares out, float lineTexel) {
        this.out = out;
        this.lineTexel = lineTexel;
    }

    void square(double x, double y, double z, float half, int rgb, float alpha) {
        if (alpha >= FAINTEST) {
            out.square(x, y, z, half, rgb, Math.min(1.0F, alpha));
        }
    }

    @Override
    public void ribbon(double ax, double ay, double az, double bx, double by, double bz, float coreR, float coreG, float coreB,
                       float coreI, float coreW, float glowR, float glowG, float glowB, float glowI, float glowW, float tintR,
                       float tintG, float tintB, float tintA, float i0, float i1) {
        double length = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int steps = Math.max(1, (int) Math.round(length / lineTexel));
        for (int i = 0; i < steps; i++) {
            double k = (i + 0.5) / steps;
            float strength = (float) (i0 + (i1 - i0) * k) * glowI / LINE_FULL;
            square(ax + (bx - ax) * k, ay + (by - ay) * k, az + (bz - az) * k, lineTexel / 2.0F,
                    strength > 0.6F ? SelfOverwriteHandView.LITE : SelfOverwriteHandView.MID, strength * 0.9F);
        }
    }

    @Override
    public void glow(double x, double y, double z, float radius, float r, float g, float b, float intensity) {
        square(x, y, z, radius * 0.5F, SelfOverwriteHandView.LITE, intensity / GLOW_FULL);
    }

    @Override
    public void smoke(double x, double y, double z, float radius, float r, float g, float b, float alpha, int seed, float rot,
                      float soft, boolean skyLit) {}

    /** Every flake of this light glows as well, and that is what is drawn. */
    @Override
    public void flake(double x, double y, double z, float radius, float rot, float r, float g, float b, float alpha, float soft,
                      boolean skyLit) {}

    @Override
    public void flakeGlow(double x, double y, double z, float radius, float rot, float r, float g, float b, float intensity) {
        square(x, y, z, radius, SelfOverwriteHandView.MID, intensity / FLAKE_FULL);
    }

    @Override
    public void light(double x, double y, double z, float r, float g, float b, float intensity, float r0, float rMax) {}

    @Override
    public void scorch(double x, double y, double z, float seedPhase, float age, float level) {}

    @Override
    public void heat(double x0, double y0, double z0, double x1, double y1, double z1, float ampPx, float t) {}

    @Override
    public void surfaceGlow(double x, double y, double z, float bound, float tolerance, float[] gaussians, float amount) {}

    @Override
    public void ring(double x, double y, double z, float nx, float ny, float nz, float radius, float width, float strength,
                     float vapour, float noiseOffset) {}
}
