package rotp.addons.twoh.client.env.real;

import static org.lwjgl.opengl.GL33C.*;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxRenderer;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;
import rotp.addons.twoh.client.canonfx.real.RealFxView;
import rotp.addons.twoh.client.env.EnvLook;

/**
 * The environment rules' realistic pass on the GPU (env_pass.fsh), pure GL: the frame copied (the pass reads the copy,
 * never the target it writes), then the relight, the horizon band, the media and the pressed dust written over the frame
 * (its alpha left alone). Its own copy target, made on first use and dropped after ten seconds unused; the GL state
 * saved before and put back after.
 */
@OnlyIn(Dist.CLIENT)
public final class RealEnvPass {
    public static final String PROGRAM = "env_pass";
    public static final RealFxShaders.Spec SPEC = RealFxShaders.Spec.fullscreen(PROGRAM, "env_pass.fsh");
    public static final int MAX_ZONES = 4;
    private static final long IDLE_NANOS = 10_000_000_000L;

    /**
     * One frame's rules (up to four, vec4 each: see env_pass.fsh) and the camera's light, the world's fog colour, the
     * dust's colour.
     */
    public record Params(int count, float[] geo, float[] in, float[] out, float[] haze, float[] colour, float[] camLight,
                         float[] band, float[] dust) {
        public static Params empty() {
            return new Params(0, new float[16], new float[16], new float[16], new float[16], new float[16], new float[3],
                    new float[3], new float[3]);
        }
    }

    private int width;
    private int height;
    private int copy;
    private int copyFbo;
    private int vao;
    private long lastUsed;

    /** The pass over the frame; {@code depthA} 0: no depth this frame (everything is the sky). */
    public void draw(int frameTexture, int frameFbo, int w, int h, RealFxView view, int depthA, Params p, long nowNanos) {
        RealFxGl.Saved saved = new RealFxGl.Saved();
        try {
            RealFxGl.plain();
            RealFxTables.upload();
            size(w, h);
            lastUsed = nowNanos;
            RealFxProgram prog = RealFxShaders.require(PROGRAM);
            prog.use();
            glBindVertexArray(vao);
            RealFxGl.blend(RealFxGl.Blend.NONE);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, frameFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
            glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            glBindFramebuffer(GL_FRAMEBUFFER, frameFbo);
            glViewport(0, 0, w, h);
            RealFxRenderer.common(prog, view, w, h);
            if (prog.location("DepthA") >= 0) {
                prog.sampler("DepthA", RealFxRenderer.UNIT_DEPTH, GL_TEXTURE_2D, depthA);
            }
            prog.setInt("HasDepth", depthA != 0 ? 1 : 0).setInt("ZoneCount", Math.min(p.count(), MAX_ZONES));
            prog.setVec4Array("ZoneGeo", p.geo(), MAX_ZONES).setVec4Array("ZoneIn", p.in(), MAX_ZONES)
                    .setVec4Array("ZoneOut", p.out(), MAX_ZONES).setVec4Array("ZoneHaze", p.haze(), MAX_ZONES)
                    .setVec4Array("ZoneColour", p.colour(), MAX_ZONES);
            prog.set("CamLight", p.camLight()[0], p.camLight()[1], p.camLight()[2]);
            prog.set("BandColour", p.band()[0], p.band()[1], p.band()[2]);
            prog.set("DustColour", p.dust()[0], p.dust()[1], p.dust()[2]);
            prog.set("RelightRange", EnvLook.RELIGHT_MIN, EnvLook.RELIGHT_MAX);
            prog.sampler("Frame", 1, GL_TEXTURE_2D, copy);
            glColorMask(true, true, true, false);
            RealFxRenderer.fullscreen();
            glColorMask(true, true, true, true);
        } finally {
            saved.close();
        }
    }

    private void size(int w, int h) {
        if (w == width && h == height && copy != 0) {
            return;
        }
        release();
        width = w;
        height = h;
        copy = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, false, 1);
        copyFbo = RealFxGl.framebuffer(copy);
        if (vao == 0) {
            vao = glGenVertexArrays();
        }
    }

    /** Drops the copy after ten seconds unused (render thread). */
    public void releaseIdle(long nowNanos) {
        if (copy != 0 && nowNanos - lastUsed > IDLE_NANOS) {
            RealFxGl.saving(this::release);
        }
    }

    private void release() {
        RealFxGl.deleteFramebuffer(copyFbo);
        RealFxGl.deleteTexture(copy);
        copy = copyFbo = 0;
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
