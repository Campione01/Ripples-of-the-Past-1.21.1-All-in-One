package rotp.addons.twoh.client.canonfx.haze.real;

import static org.lwjgl.opengl.GL33C.*;

import org.jetbrains.annotations.Nullable;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxRenderer;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;
import rotp.addons.twoh.client.canonfx.real.RealFxView;

/**
 * The Haze film on the GPU (CANON-FX.md 12.4.4), pure GL, over the finished frame in the GUI: the thickness at a quarter
 * of the frame's size with its slope beside it, the frame copied into linear light with its mip levels, the diffusion
 * (a Gaussian of 0.25 % of the height x the setting, at half size, or at a quarter from 3 pixels wide), the glare (the
 * bright parts of the sixteenth level spread by 3.5 % of the height), and the film written over the frame (its alpha
 * left alone). Its own targets, made on
 * first use and dropped after ten seconds unused. The GL state is saved before and put back after.
 */
@OnlyIn(Dist.CLIENT)
public final class RealHazePass {
    public static final String PROGRAM = "haze";
    public static final RealFxShaders.Spec SPEC = RealFxShaders.Spec.fullscreen(PROGRAM, "haze.fsh");
    public static final float BLUR = 0.0025F;
    public static final float GLARE_SIGMA = 0.035F;
    private static final int LEVELS = 5;
    private static final long IDLE_NANOS = 10_000_000_000L;

    private int width;
    private int height;
    private int lin;
    private int linFbo;
    private int thick;
    private int thickFbo;
    private int slope;
    private int slopeFbo;
    private final int[] quarter = new int[2];
    private final int[] quarterFbo = new int[2];
    private final int[] half = new int[2];
    private final int[] halfFbo = new int[2];
    private final int[] small = new int[2];
    private final int[] smallFbo = new int[2];
    private int vao;
    private long lastUsed;

    /**
     * The film over the frame. {@code view}: the frame's camera (null: no depth); {@code depthA}: depth copy A of this
     * frame or 0; {@code alpha}: the classic opacity; {@code time}: ticks; {@code setting}: the accessibility setting.
     */
    public void draw(int frameTexture, int frameFbo, int w, int h, @Nullable RealFxView view, int depthA, float alpha, float time,
                     float setting, long nowNanos) {
        RealFxGl.Saved saved = new RealFxGl.Saved();
        try {
            RealFxGl.plain();
            RealFxTables.upload();
            size(w, h);
            lastUsed = nowNanos;
            RealFxView v = view != null && view.width() == w && view.height() == h ? view : RealHazePass.flat(w, h, time);
            boolean depth = view != null && depthA != 0 && v == view;
            RealFxProgram p = RealFxShaders.require(PROGRAM);
            p.use();
            glBindVertexArray(vao);
            RealFxRenderer.mark("start");
            RealFxGl.blend(RealFxGl.Blend.NONE);
            int qw = Math.max(1, w / 4);
            int qh = Math.max(1, h / 4);
            // the thickness
            target(thickFbo, qw, qh);
            common(p, v, qw, qh, depth ? depthA : 0);
            p.setInt("Mode", 0).set("Alpha", alpha).set("FilmTime", time);
            RealFxRenderer.fullscreen();
            target(slopeFbo, qw, qh);
            p.setInt("Mode", 5).set("SrcTexel", 1.0F / qw, 1.0F / qh).sampler("Src", 1, GL_TEXTURE_2D, thick);
            RealFxRenderer.fullscreen();
            RealFxRenderer.mark("thickness");
            // the frame in linear light, and its levels
            target(linFbo, w, h);
            common(p, v, w, h, depth ? depthA : 0);
            p.setInt("Mode", 1).sampler("Src", 1, GL_TEXTURE_2D, frameTexture);
            RealFxRenderer.fullscreen();
            RealFxGl.bind(1, GL_TEXTURE_2D, lin);
            RealFxRenderer.mark("copy");
            glGenerateMipmap(GL_TEXTURE_2D);
            RealFxRenderer.mark("levels");
            // the diffusion: at half size, or at a quarter once it is 3 frame pixels wide
            float sigmaFull = BLUR * h * setting;
            boolean blur = sigmaFull >= 0.6F;
            boolean coarse = sigmaFull >= 3.0F;
            int div = coarse ? 4 : 2;
            int bw = Math.max(1, w / div);
            int bh = Math.max(1, h / div);
            int[] tex = coarse ? quarter : half;
            int[] fbo = coarse ? quarterFbo : halfFbo;
            if (blur) {
                gaussian(p, v, lin, fbo[0], bw, bh, 1.0F, 0.0F, sigmaFull / div, depthA, depth);
                gaussian(p, v, tex[0], fbo[1], bw, bh, 0.0F, 1.0F, sigmaFull / div, depthA, depth);
            }
            RealFxRenderer.mark("diffusion");
            // the glare, at a sixteenth
            int sw = Math.max(1, w / 16);
            int sh = Math.max(1, h / 16);
            target(smallFbo[0], sw, sh);
            common(p, v, sw, sh, depth ? depthA : 0);
            p.setInt("Mode", 3).set("SrcTexel", 1.0F / sw, 1.0F / sh).sampler("Src", 1, GL_TEXTURE_2D, lin);
            RealFxRenderer.fullscreen();
            float gs = GLARE_SIGMA * h / 16.0F;
            gaussian(p, v, small[0], smallFbo[1], sw, sh, 1.0F, 0.0F, gs, depthA, depth);
            gaussian(p, v, small[1], smallFbo[0], sw, sh, 0.0F, 1.0F, gs, depthA, depth);
            RealFxRenderer.mark("glare");
            // the film
            target(frameFbo, w, h);
            common(p, v, w, h, depth ? depthA : 0);
            p.setInt("Mode", 4).setInt("HasBlur", blur ? 1 : 0).setInt("HasDepth", depth ? 1 : 0);
            p.sampler("Lin", 1, GL_TEXTURE_2D, lin).sampler("Thick", 2, GL_TEXTURE_2D, slope)
                    .sampler("Blur", 3, GL_TEXTURE_2D, blur ? tex[1] : lin).sampler("Glare", 4, GL_TEXTURE_2D, small[0]);
            glColorMask(true, true, true, false);
            RealFxRenderer.fullscreen();
            glColorMask(true, true, true, true);
            RealFxRenderer.mark("film");
        } finally {
            saved.close();
        }
    }

    private static void common(RealFxProgram p, RealFxView v, int tw, int th, int depthA) {
        RealFxRenderer.common(p, v, tw, th);
        if (p.location("DepthA") >= 0) {
            p.sampler("DepthA", RealFxRenderer.UNIT_DEPTH, GL_TEXTURE_2D, depthA);
        }
    }

    private void gaussian(RealFxProgram p, RealFxView v, int src, int fbo, int w, int h, float dx, float dy, float sigma,
                          int depthA, boolean depth) {
        target(fbo, w, h);
        common(p, v, w, h, depth ? depthA : 0);
        p.setInt("Mode", 2).set("SrcTexel", 1.0F / w, 1.0F / h).set("Direction", dx, dy).set("Sigma", Math.max(sigma, 0.5F));
        p.sampler("Src", 1, GL_TEXTURE_2D, src);
        RealFxRenderer.fullscreen();
    }

    private static void target(int fbo, int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, w, h);
    }

    /** A camera for a frame with no realistic step this frame: the noise and the sizes are all the film needs then. */
    static RealFxView flat(int w, int h, float time) {
        org.joml.Matrix4f id = new org.joml.Matrix4f();
        org.joml.Vector3f z = new org.joml.Vector3f(0.0F, 0.0F, -1.0F);
        return new RealFxView(w, h, id, id, 0, 0, 0, z, new org.joml.Vector3f(1, 0, 0), new org.joml.Vector3f(0, 1, 0), 1.0F,
                1.0F, 1.0F, time, new org.joml.Vector3f(0, 1, 0), new org.joml.Vector3f(), new org.joml.Vector3f());
    }

    private void size(int w, int h) {
        if (w == width && h == height && lin != 0) {
            return;
        }
        release();
        width = w;
        height = h;
        // 16-bit: a packed 11/10-bit float costs 0.03 ms less at 4K but bands a smooth sky by about 2 levels
        lin = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, w, h, true, LEVELS);
        linFbo = RealFxGl.framebuffer(lin);
        thick = RealFxGl.texture2d(GL_R16F, GL_RED, GL_FLOAT, Math.max(1, w / 4), Math.max(1, h / 4), true, 1);
        thickFbo = RealFxGl.framebuffer(thick);
        slope = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, Math.max(1, w / 4), Math.max(1, h / 4), true, 1);
        slopeFbo = RealFxGl.framebuffer(slope);
        for (int i = 0; i < 2; i++) {
            half[i] = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, Math.max(1, w / 2), Math.max(1, h / 2), true, 1);
            halfFbo[i] = RealFxGl.framebuffer(half[i]);
            small[i] = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, Math.max(1, w / 16), Math.max(1, h / 16), true, 1);
            smallFbo[i] = RealFxGl.framebuffer(small[i]);
            quarter[i] = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, Math.max(1, w / 4), Math.max(1, h / 4), true, 1);
            quarterFbo[i] = RealFxGl.framebuffer(quarter[i]);
        }
        if (vao == 0) {
            vao = glGenVertexArrays();
        }
    }

    /** Drops the targets after ten seconds unused (render thread). */
    public void releaseIdle(long nowNanos) {
        if (lin != 0 && nowNanos - lastUsed > IDLE_NANOS) {
            RealFxGl.saving(this::release);
        }
    }

    private void release() {
        RealFxGl.deleteFramebuffer(linFbo);
        RealFxGl.deleteTexture(lin);
        RealFxGl.deleteFramebuffer(thickFbo);
        RealFxGl.deleteTexture(thick);
        RealFxGl.deleteFramebuffer(slopeFbo);
        RealFxGl.deleteTexture(slope);
        slope = slopeFbo = 0;
        for (int i = 0; i < 2; i++) {
            RealFxGl.deleteFramebuffer(halfFbo[i]);
            RealFxGl.deleteTexture(half[i]);
            RealFxGl.deleteFramebuffer(smallFbo[i]);
            RealFxGl.deleteTexture(small[i]);
            RealFxGl.deleteFramebuffer(quarterFbo[i]);
            RealFxGl.deleteTexture(quarter[i]);
            halfFbo[i] = half[i] = smallFbo[i] = small[i] = quarterFbo[i] = quarter[i] = 0;
        }
        lin = linFbo = thick = thickFbo = 0;
        width = height = 0;
    }

    public void close() {
        release();
        if (vao != 0) {
            glDeleteVertexArrays(vao);
            vao = 0;
        }
    }
}
