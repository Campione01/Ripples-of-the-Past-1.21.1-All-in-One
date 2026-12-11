package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The bloom of every emission (CANON-FX.md 12.3; the black hole's three Gaussians of 0.4, 1.3 and 4 % of the frame's
 * height, weights 0.12, 0.07, 0.025): the saturated light taken down to a quarter, then to an eighth and a sixteenth,
 * each level blurred across and down.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxBloom {
    public static final float[] SIGMA = {0.004F, 0.013F, 0.04F};
    public static final float[] WEIGHT = {0.12F, 0.07F, 0.025F};
    /** How far past the effects the bloom reaches: three of the widest sigma, of the frame's height. */
    public static final float MARGIN = 3.0F * 0.04F;

    private RealFxBloom() {}

    /** Draws the bloom of the free, line and surface light (each may be the black texture) into targets' levels 2, 5, 8. */
    static void draw(RealFxView v, RealFxTargets t, int emit, int lines, int surface) {
        RealFxProgram p = RealFxShaders.require(RealFxShaders.BLOOM);
        p.use();
        RealFxRenderer.common(p, v, t.bloomW[0], t.bloomH[0]);
        RealFxGl.blend(RealFxGl.Blend.NONE);
        RealFxGl.scissor(null);
        // a quarter, from the frame-size layers
        target(t.bloomFbo[0], t.bloomW[0], t.bloomH[0]);
        p.setInt("Mode", 0).set("Factor", 4.0F).set("SrcTexel", 1.0F / v.width(), 1.0F / v.height());
        p.sampler("Emit", 1, GL_TEXTURE_2D, emit).sampler("Lines", 2, GL_TEXTURE_2D, lines)
                .sampler("Surface", 3, GL_TEXTURE_2D, surface).sampler("Src", 4, GL_TEXTURE_2D, t.black());
        RealFxRenderer.fullscreen();
        int[] from = {-1, 0, 3};
        for (int level = 0; level < 3; level++) {
            int down = level * 3;
            if (level > 0) {
                // an eighth and a sixteenth: halve the level before (bilinear, two by two)
                int src = from[level];
                target(t.bloomFbo[down], t.bloomW[down], t.bloomH[down]);
                p.setInt("Mode", 1).set("SrcTexel", 1.0F / t.bloomW[src], 1.0F / t.bloomH[src]).set("Direction", 0.0F, 0.0F)
                        .set("Sigma", 0.5F);
                p.sampler("Src", 4, GL_TEXTURE_2D, t.bloomTex[src]);
                halve(p, t, src, down);
            }
            float sigma = SIGMA[level] * v.height() / (4 << level);
            gaussian(p, t, down, down + 1, 1.0F, 0.0F, sigma);
            gaussian(p, t, down + 1, down + 2, 0.0F, 1.0F, sigma);
        }
    }

    private static void halve(RealFxProgram p, RealFxTargets t, int src, int dst) {
        // the Gaussian pass with no direction reads one bilinear sample at this texel's centre in the larger level
        p.set("SrcTexel", 1.0F / t.bloomW[dst], 1.0F / t.bloomH[dst]);
        RealFxRenderer.fullscreen();
    }

    private static void gaussian(RealFxProgram p, RealFxTargets t, int from, int to, float dx, float dy, float sigma) {
        target(t.bloomFbo[to], t.bloomW[to], t.bloomH[to]);
        p.setInt("Mode", 1).set("SrcTexel", 1.0F / t.bloomW[from], 1.0F / t.bloomH[from]).set("Direction", dx, dy)
                .set("Sigma", Math.max(sigma, 0.5F));
        p.sampler("Src", 4, GL_TEXTURE_2D, t.bloomTex[from]);
        RealFxRenderer.fullscreen();
    }

    private static void target(int fbo, int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, w, h);
    }
}
