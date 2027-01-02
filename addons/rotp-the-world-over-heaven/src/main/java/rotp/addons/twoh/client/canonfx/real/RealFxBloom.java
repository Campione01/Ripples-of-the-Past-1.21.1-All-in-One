package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The bloom of every emission (CANON-FX.md 12.3; the black hole's three Gaussians of 0.4, 1.3 and 4 % of the frame's
 * height, weights 0.12, 0.07, 0.025): the saturated light taken down to a quarter, then to an eighth and a sixteenth,
 * each level blurred across and down. Only the part of each level is drawn that the composite's rectangle needs.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxBloom {
    public static final float[] SIGMA = {0.004F, 0.013F, 0.04F};
    public static final float[] WEIGHT = {0.12F, 0.07F, 0.025F};
    /** How far past the effects the bloom reaches: three of the widest sigma, of the frame's height. */
    public static final float MARGIN = 3.0F * 0.04F;

    private static final int LEVELS = 3;
    /** Texels a pass may read past those it is meant to: the neighbour the filter takes in, and one for the rounding of places. */
    private static final int READ_PAST = 2;

    private RealFxBloom() {}

    private static float sigma(int level, int frameHeight) {
        return Math.max(SIGMA[level] * frameHeight / (4 << level), 0.5F);
    }

    /** How many texels each way a blur of this sigma reads. */
    private static int radius(float sigma) {
        return (int) Math.ceil(3.0F * sigma);
    }

    /**
     * The part of each of the nine targets that is needed for the bloom inside a rectangle of the frame, each (x, y, w, h) in
     * its own texels: from the last pass back, what a pass reads for its part is the part of the one before. Outside of them
     * the targets hold what an earlier frame has left there, and nothing reads it.
     *
     * @param rect   (x, y, w, h) in frame pixels, inside the frame
     * @param widths the targets' widths, {@code heights}: their heights
     */
    static int[][] parts(int[] rect, int frameWidth, int frameHeight, int[] widths, int[] heights) {
        int[][] parts = new int[3 * LEVELS][];
        int[] smaller = null;
        for (int level = LEVELS - 1; level >= 0; level--) {
            int i = level * 3;
            int w = widths[i];
            int h = heights[i];
            int radius = radius(sigma(level, frameHeight)) + READ_PAST;
            // the composite reads the last one, filtered
            int[] shown = onto(new int[] {rect[0], rect[1], rect[0] + rect[2], rect[1] + rect[3]}, frameWidth, frameHeight, w, h);
            int[] across = grown(shown, READ_PAST, radius, w, h);
            int[] first = grown(across, radius, READ_PAST, w, h);
            if (smaller != null) {
                // and the next smaller level is made from the first
                int[] halved = onto(smaller, widths[i + 3], heights[i + 3], w, h);
                first = new int[] {Math.min(first[0], halved[0]), Math.min(first[1], halved[1]), Math.max(first[2], halved[2]),
                        Math.max(first[3], halved[3])};
            }
            smaller = first;
            parts[i] = sized(first);
            parts[i + 1] = sized(across);
            parts[i + 2] = sized(shown);
        }
        return parts;
    }

    /** Corners (x0, y0, x1, y1) in a target of another size, with what the filter reads round them. */
    private static int[] onto(int[] box, int fromW, int fromH, int w, int h) {
        return grown(new int[] {(int) Math.floor(box[0] * (double) w / fromW), (int) Math.floor(box[1] * (double) h / fromH),
                (int) Math.ceil(box[2] * (double) w / fromW), (int) Math.ceil(box[3] * (double) h / fromH)}, READ_PAST, READ_PAST, w, h);
    }

    private static int[] grown(int[] box, int x, int y, int w, int h) {
        return new int[] {Math.max(0, box[0] - x), Math.max(0, box[1] - y), Math.min(w, box[2] + x), Math.min(h, box[3] + y)};
    }

    private static int[] sized(int[] box) {
        return new int[] {box[0], box[1], box[2] - box[0], box[3] - box[1]};
    }

    /**
     * Draws the bloom of the free, line and surface light (each may be the black texture) into targets' levels 2, 5, 8, as far
     * as it is seen inside {@code rect} (x, y, w, h in frame pixels).
     */
    static void draw(RealFxView v, RealFxTargets t, int emit, int lines, int surface, int[] rect) {
        int[][] parts = parts(rect, v.width(), v.height(), t.bloomW, t.bloomH);
        RealFxProgram p = RealFxShaders.require(RealFxShaders.BLOOM);
        p.use();
        RealFxRenderer.common(p, v, t.bloomW[0], t.bloomH[0]);
        RealFxGl.blend(RealFxGl.Blend.NONE);
        // a quarter, from the frame-size layers
        target(t, 0, parts);
        p.setInt("Mode", 0).set("Factor", 4.0F).set("SrcTexel", 1.0F / v.width(), 1.0F / v.height());
        p.sampler("Emit", 1, GL_TEXTURE_2D, emit).sampler("Lines", 2, GL_TEXTURE_2D, lines)
                .sampler("Surface", 3, GL_TEXTURE_2D, surface).sampler("Src", 4, GL_TEXTURE_2D, t.black());
        RealFxRenderer.fullscreen();
        int[] from = {-1, 0, 3};
        for (int level = 0; level < LEVELS; level++) {
            int down = level * 3;
            if (level > 0) {
                // an eighth and a sixteenth: halve the level before (bilinear, two by two)
                int src = from[level];
                target(t, down, parts);
                p.setInt("Mode", 1).set("SrcTexel", 1.0F / t.bloomW[src], 1.0F / t.bloomH[src]).set("Direction", 0.0F, 0.0F)
                        .set("Sigma", 0.5F).setInt("Radius", radius(0.5F));
                p.sampler("Src", 4, GL_TEXTURE_2D, t.bloomTex[src]);
                halve(p, t, src, down);
            }
            float sigma = sigma(level, v.height());
            gaussian(p, t, down, down + 1, 1.0F, 0.0F, sigma, parts);
            gaussian(p, t, down + 1, down + 2, 0.0F, 1.0F, sigma, parts);
        }
        RealFxGl.scissor(null);
    }

    private static void halve(RealFxProgram p, RealFxTargets t, int src, int dst) {
        // the Gaussian pass with no direction reads one bilinear sample at this texel's centre in the larger level
        p.set("SrcTexel", 1.0F / t.bloomW[dst], 1.0F / t.bloomH[dst]);
        RealFxRenderer.fullscreen();
    }

    private static void gaussian(RealFxProgram p, RealFxTargets t, int from, int to, float dx, float dy, float sigma, int[][] parts) {
        target(t, to, parts);
        p.setInt("Mode", 1).set("SrcTexel", 1.0F / t.bloomW[from], 1.0F / t.bloomH[from]).set("Direction", dx, dy)
                .set("Sigma", sigma).setInt("Radius", radius(sigma));
        p.sampler("Src", 4, GL_TEXTURE_2D, t.bloomTex[from]);
        RealFxRenderer.fullscreen();
    }

    private static void target(RealFxTargets t, int i, int[][] parts) {
        glBindFramebuffer(GL_FRAMEBUFFER, t.bloomFbo[i]);
        glViewport(0, 0, t.bloomW[i], t.bloomH[i]);
        RealFxGl.scissor(parts[i]);
    }
}
